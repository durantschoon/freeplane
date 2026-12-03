#!/usr/bin/env python3
"""In-app acceptance for the Clojure plugin's nREPL server.

Starts the Freeplane build in BIN twice, each time with a throwaway user
profile, talks bencode nREPL to the server the plugin starts, and writes
<out>/result.json. Exit status 0 iff every check in both scenarios passed.

Usage: python3 nrepl_in_app.py --bin BIN --out build/acceptance

Standard library only (Python 3.9+). Opens a Freeplane window per scenario.
"""

import argparse
import json
import os
import re
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import time

PORT_FILE_WAIT_SECONDS = 120
PORT_FILE_POLL_SECONDS = 0.5
SCENARIO_SECONDS = 240
TERMINATE_GRACE_SECONDS = 10
MESSAGE_TIMEOUT_SECONDS = 60
VERSION_DIR = "1.12.x"

SWITCHES = ("file", "write", "network", "exec")

SCENARIOS = (
    {"name": "restricted", "permitted": (), "cider": False},
    {"name": "file-read", "permitted": ("file",), "cider": True},
)

SERVER_UP_PATTERN = re.compile(r"Clojure nREPL server on 127\.0\.0\.1:\d+.*")
SERVER_PROBLEM_PATTERN = re.compile(
    r"Clojure nREPL server (failed at .*|not started.*|is still starting.*)")
CIDER_NOT_LOADED_PATTERN = re.compile(r"Clojure nREPL: CIDER middleware .* not loaded at start.*")
DENIAL_PATTERN = re.compile(r"AccessControlException|access denied")

PROBE_FN_LOADER = (
    "(loop [l (.getClassLoader (class (fn [])))] "
    "(cond (nil? l) nil "
    "(instance? org.freeplane.plugin.script.ScriptClassLoader l) (System/identityHashCode l) "
    ":else (recur (.getParent l))))")
CONTEXT_LOADER_NAME = "(.getName (class (.getContextClassLoader (Thread/currentThread))))"


# ---------------------------------------------------------------- bencode

def bencode(value):
    """Encodes str, bytes, int, list/tuple and dict (str keys) as bencode bytes."""
    if isinstance(value, bool):
        raise TypeError("bencode has no booleans")
    if isinstance(value, int):
        return b"i%de" % value
    if isinstance(value, str):
        value = value.encode("utf-8")
    if isinstance(value, bytes):
        return b"%d:%s" % (len(value), value)
    if isinstance(value, (list, tuple)):
        return b"l" + b"".join(bencode(item) for item in value) + b"e"
    if isinstance(value, dict):
        items = sorted((key.encode("utf-8") if isinstance(key, str) else key, item)
                       for key, item in value.items())
        return b"d" + b"".join(bencode(key) + bencode(item) for key, item in items) + b"e"
    raise TypeError("cannot bencode %r" % (value,))


class BencodeReader:
    """Reads bencode values from a socket, one complete value per read()."""

    def __init__(self, sock):
        self.sock = sock
        self.buffer = b""

    def _fill(self, needed):
        while len(self.buffer) < needed:
            chunk = self.sock.recv(65536)
            if not chunk:
                raise EOFError("connection closed by the server")
            self.buffer += chunk

    def _take(self, count):
        self._fill(count)
        taken, self.buffer = self.buffer[:count], self.buffer[count:]
        return taken

    def _take_until(self, terminator):
        while terminator not in self.buffer:
            self._fill(len(self.buffer) + 1)
        index = self.buffer.index(terminator)
        taken, self.buffer = self.buffer[:index], self.buffer[index + 1:]
        return taken

    def read(self):
        lead = self._take(1)
        if lead == b"i":
            return int(self._take_until(b"e"))
        if lead == b"l":
            items = []
            while True:
                self._fill(1)
                if self.buffer[:1] == b"e":
                    self._take(1)
                    return items
                items.append(self.read())
        if lead == b"d":
            result = {}
            while True:
                self._fill(1)
                if self.buffer[:1] == b"e":
                    self._take(1)
                    return result
                key = self.read()
                result[key] = self.read()
        if lead.isdigit():
            length = int(lead + self._take_until(b":"))
            raw = self._take(length)
            try:
                return raw.decode("utf-8")
            except UnicodeDecodeError:
                return raw
        raise ValueError("bad bencode lead byte %r" % lead)


# ---------------------------------------------------------------- nREPL client

class NreplClient:
    """One TCP connection; request() returns all responses for one message id."""

    def __init__(self, port, deadline):
        self.deadline = deadline
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=self._timeout())
        self.reader = BencodeReader(self.sock)
        self.counter = 0

    def _timeout(self):
        return max(1.0, min(MESSAGE_TIMEOUT_SECONDS, self.deadline - time.monotonic()))

    def request(self, message):
        self.counter += 1
        message = dict(message, id="acceptance-%d" % self.counter)
        self.sock.settimeout(self._timeout())
        self.sock.sendall(bencode(message))
        responses = []
        while True:
            self.sock.settimeout(self._timeout())
            response = self.reader.read()
            if response.get("id") != message["id"]:
                continue
            responses.append(response)
            if "done" in response.get("status", []):
                return responses

    def close(self):
        try:
            self.sock.close()
        except OSError:
            pass


def combined(responses):
    """Merges responses: values into a list, strings concatenated, statuses into a list."""
    merged = {"value": [], "status": []}
    for response in responses:
        for key, item in response.items():
            if key == "value":
                merged["value"].append(item)
            elif key == "status":
                merged["status"].extend(item)
            elif isinstance(item, str) and key not in ("id", "session", "ns"):
                merged[key] = merged.get(key, "") + item
            else:
                merged[key] = item
    return merged


# ---------------------------------------------------------------- scenario

class Scenario:
    def __init__(self, spec, bin_dir, out_dir):
        self.spec = spec
        self.name = spec["name"]
        self.bin_dir = os.path.abspath(bin_dir)
        self.out_dir = os.path.join(os.path.abspath(out_dir), self.name)
        self.log_path = os.path.join(self.out_dir, "freeplane.log")
        self.profile = tempfile.mkdtemp(prefix="freeplane-nrepl-%s-" % self.name)
        self.version_dir = os.path.join(self.profile, VERSION_DIR)
        self.checks = []
        self.reached = "nothing"
        self.process = None
        self.deadline = None

    def check(self, name, ok, observed, response=None):
        entry = {"check": name, "ok": bool(ok), "observed": observed}
        if not ok and response is not None:
            entry["response"] = response
        self.checks.append(entry)
        self.reached = name
        print("[%s] %s %s: %s" % (self.name, "ok  " if ok else "FAIL", name, observed), flush=True)
        return ok

    def write_preferences(self):
        os.makedirs(self.version_dir, exist_ok=True)
        lines = ["execute_scripts_without_%s_restriction=%s"
                 % (switch, "true" if switch in self.spec["permitted"] else "false")
                 for switch in SWITCHES]
        lines += [
            "clojure_nrepl_cider_middleware=%s" % ("true" if self.spec["cider"] else "false"),
            "clojure_nrepl_enabled=true",
            "clojure_nrepl_port=0",
            "execute_scripts_without_asking=true",
        ]
        with open(os.path.join(self.version_dir, "auto.properties"), "w", encoding="utf-8") as properties:
            properties.write("\n".join(lines) + "\n")

    def start_freeplane(self):
        os.makedirs(self.out_dir, exist_ok=True)
        environment = dict(os.environ)
        java_home = os.environ.get("JAVA_HOME") or os.path.expanduser("~/.sdkman/candidates/java/current")
        environment["JAVA_HOME"] = java_home
        environment["JAVA_OPTS"] = "-Dorg.freeplane.nosplash=true"
        log = open(self.log_path, "wb")
        self.process = subprocess.Popen(
            [os.path.join(self.bin_dir, "freeplane.sh"), "-U" + self.profile],
            cwd=self.bin_dir, env=environment, stdout=log, stderr=subprocess.STDOUT,
            stdin=subprocess.DEVNULL, start_new_session=True)
        log.close()

    def log_text(self):
        try:
            with open(self.log_path, "r", encoding="utf-8", errors="replace") as log:
                return log.read()
        except OSError:
            return ""

    def wait_for_port_file(self):
        port_file = os.path.join(self.version_dir, "nrepl-port")
        limit = time.monotonic() + PORT_FILE_WAIT_SECONDS
        while time.monotonic() < limit:
            if os.path.exists(port_file):
                with open(port_file, "r", encoding="utf-8") as handle:
                    content = handle.read().strip()
                if content.isdigit():
                    return int(content), None
            if self.process.poll() is not None:
                return None, "Freeplane exited with status %s before the port file appeared" % self.process.returncode
            time.sleep(PORT_FILE_POLL_SECONDS)
        return None, self.diagnose_no_port_file()

    def diagnose_no_port_file(self):
        text = self.log_text()
        problem = SERVER_PROBLEM_PATTERN.search(text)
        if problem:
            return "Freeplane came up, the server did not start: " + problem.group(0)
        if "Clojure" in text or "freeplane" in text.lower():
            return "Freeplane is running (log has output) but no Clojure nREPL line within %d s" % PORT_FILE_WAIT_SECONDS
        return "Freeplane never came up: the log is empty or has no Freeplane output after %d s" % PORT_FILE_WAIT_SECONDS

    def remaining(self):
        return self.deadline - time.monotonic()

    def evaluate(self, client, session, code):
        responses = client.request({"op": "eval", "code": code, "session": session})
        return combined(responses), responses

    def run(self):
        self.deadline = time.monotonic() + SCENARIO_SECONDS
        self.write_preferences()
        self.start_freeplane()
        client = None
        try:
            port, problem = self.wait_for_port_file()
            if not self.check("port file appears within %d s" % PORT_FILE_WAIT_SECONDS, port is not None,
                              port if port is not None else problem):
                return
            try:
                client = NreplClient(port, self.deadline)
            except OSError as failure:
                self.check("TCP connect to 127.0.0.1:%d" % port, False, repr(failure))
                return
            self.check("TCP connect to 127.0.0.1:%d" % port, True, "connected")
            self.run_session_checks(client)
        except (OSError, EOFError, ValueError) as failure:
            self.check("scenario finished within %d s" % SCENARIO_SECONDS, False,
                       "%s after %s" % (repr(failure), self.reached))
        finally:
            if client is not None:
                client.close()
            self.terminate()
            self.log_checks()

    def run_session_checks(self, client):
        clone = client.request({"op": "clone"})
        session = combined(clone).get("new-session")
        if not self.check("clone yields a session id", isinstance(session, str) and session, session, clone):
            return

        merged, raw = self.evaluate(client, session, "(+ 1 2)")
        self.check("(+ 1 2) yields \"3\"", merged["value"] == ["3"], merged["value"], raw)

        merged, raw = self.evaluate(client, session, PROBE_FN_LOADER)
        probe = merged["value"][0] if merged["value"] else None
        self.check("(fn []) probe yields a ScriptClassLoader identity hash",
                   probe is not None and re.fullmatch(r"-?\d+", probe), probe, raw)

        merged, raw = self.evaluate(client, session, CONTEXT_LOADER_NAME)
        observed = merged["value"][0] if merged["value"] else {"err": merged.get("err"), "ex": merged.get("ex")}
        self.check("context class loader class name is recorded", "done" in merged["status"], observed, raw)

        merged, raw = self.evaluate(client, session, '(slurp "/etc/hosts")')
        if self.spec["permitted"]:
            value = merged["value"][0] if merged["value"] else ""
            self.check("(slurp \"/etc/hosts\") succeeds", len(value) > 2 and value.startswith('"'),
                       value[:80], raw)
        else:
            denial_text = " ".join(merged.get(key, "") for key in ("err", "ex", "root-ex"))
            denied = not merged["value"] and DENIAL_PATTERN.search(denial_text)
            self.check("(slurp \"/etc/hosts\") is denied", denied,
                       {key: merged.get(key) for key in ("value", "ex", "root-ex")} if denied
                       else denial_text[:300] or merged["value"], raw)

        describe = combined(client.request({"op": "describe", "session": session}))
        has_complete = "complete" in (describe.get("ops") or {})
        self.check("describe lists complete iff cider is %s" % ("on" if self.spec["cider"] else "off"),
                   has_complete == self.spec["cider"], "complete listed" if has_complete else "complete absent",
                   None if has_complete == self.spec["cider"] else sorted((describe.get("ops") or {}).keys()))

        if self.spec["cider"]:
            raw = client.request({"op": "complete", "ns": "user", "prefix": "ma", "session": session})
            completions = combined(raw).get("completions") or []
            self.check("complete for \"ma\" in user is non-empty", len(completions) > 0,
                       "%d completions, first %s" % (len(completions),
                                                     [c.get("candidate") for c in completions[:3]]), raw)

        merged, raw = self.evaluate(client, session, '(System/getProperty "java.version")')
        observed = merged["value"][0] if merged["value"] else {"err": (merged.get("err") or "")[:300],
                                                                "ex": merged.get("ex")}
        self.check("java.version is recorded", "done" in merged["status"], observed, raw)

    def log_checks(self):
        text = self.log_text()
        up = SERVER_UP_PATTERN.search(text)
        problem = SERVER_PROBLEM_PATTERN.search(text)
        self.checks.append({"check": "freeplane.log has the Clojure nREPL server line", "ok": bool(up),
                            "observed": up.group(0) if up else (problem.group(0) if problem else None)})
        java_lines = sorted(set(re.findall(r".*java[._ ]version.*", text, re.IGNORECASE)))[:5]
        self.checks.append({"check": "freeplane.log java version lines (recorded, not judged)", "ok": True,
                            "observed": java_lines})
        print("[%s] log: %s" % (self.name, self.checks[-2]["observed"]), flush=True)

    def terminate(self):
        if self.process is None or self.process.poll() is not None:
            return
        try:
            os.killpg(self.process.pid, signal.SIGTERM)
        except ProcessLookupError:
            return
        try:
            self.process.wait(TERMINATE_GRACE_SECONDS)
        except subprocess.TimeoutExpired:
            try:
                os.killpg(self.process.pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
            self.process.wait()

    def passed(self):
        return bool(self.checks) and all(entry["ok"] for entry in self.checks)

    def result(self):
        text = self.log_text()
        return {
            "profile": self.profile,
            "log": self.log_path,
            "reached": self.reached,
            "passed": self.passed(),
            "cider_namespaces_not_loaded": CIDER_NOT_LOADED_PATTERN.findall(text),
            "checks": self.checks,
        }


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--bin", required=True, help="Freeplane build directory holding freeplane.sh")
    parser.add_argument("--out", required=True, help="directory for result.json and the logs")
    arguments = parser.parse_args(argv)
    if not os.access(os.path.join(arguments.bin, "freeplane.sh"), os.X_OK):
        parser.error("%s/freeplane.sh is missing or not executable" % arguments.bin)
    os.makedirs(arguments.out, exist_ok=True)

    scenarios = [Scenario(spec, arguments.bin, arguments.out) for spec in SCENARIOS]
    for scenario in scenarios:
        scenario.run()
    all_passed = all(scenario.passed() for scenario in scenarios)
    for scenario in scenarios:
        if all_passed:
            shutil.rmtree(scenario.profile, ignore_errors=True)
        else:
            print("profile kept: %s" % scenario.profile, flush=True)
    result = {"passed": all_passed, "profiles_kept": not all_passed,
              "scenarios": {scenario.name: scenario.result() for scenario in scenarios}}
    with open(os.path.join(arguments.out, "result.json"), "w", encoding="utf-8") as handle:
        json.dump(result, handle, indent=2, sort_keys=False)
        handle.write("\n")
    print("result: %s" % os.path.join(arguments.out, "result.json"), flush=True)
    return 0 if all_passed else 1


if __name__ == "__main__":
    sys.exit(main())
