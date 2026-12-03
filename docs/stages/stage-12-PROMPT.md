# Stage 12: nREPL's own code under a permissive loader, sessions under the restricted one, proven in the running app

Host: mac (minius). Same preamble as stage 11: `J=~/.sdkman/candidates/java/current; export JAVA_HOME=$J PATH=$J/bin:$PATH;
G="./gradlew --max-workers=2 -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"`
(zsh: `${=G}`). JDK 21. This Mac has 16 GB and other agents on it: `--max-workers=2` on every Gradle call, `${=G} --stop`
before you start Freeplane, nothing else heavy in parallel. You run unattended overnight: commit with
`git -c commit.gpgsign=false commit ...` (the user re-signs), and never wait on a dialog.
Needs: the JDK, `~/.sdkman/candidates/java/current/bin/java -version 2>&1 | grep -q '"21'` succeeds; Python,
`python3 -c 'import json, socket, subprocess, sys; sys.exit(0 if sys.version_info >= (3, 9) else 1)'` succeeds;
`gradlew` and `gradle/wrapper/` are present in your worktree (`test -x ./gradlew && test -f gradle/wrapper/gradle-wrapper.jar`;
the coordinator copied them in, they are gitignored).

Read first: `docs/stages/README.md` (gates, guardrails, practices); `docs/DECISIONS.md` D-001 and **D-001a** (the design
you implement; it names the mechanism); `docs/stages/stage-11-REPORT.md` Open question 1 and Deviations 4 and 8;
`freeplane_plugin_clojure/src/main/java/org/freeplane/plugin/clojure/ClojureNreplService.java`;
`freeplane_plugin_clojure/src/main/resources/freeplane/repl/middleware.clj`;
`freeplane_plugin_script/src/main/java/org/freeplane/plugin/script/ScriptClassLoader.java:24-30,114-126`;
`ScriptingPermissions.java:112-118,138-150` and `ScriptingSecurityManager.java:36-62` (all four switches on means
`AllPermission`; network off means no `SocketPermission`); `ScriptingPolicy.java:72-90` (the loader walk).
Then nREPL 1.8.0's own source, from the jar in the Gradle cache
(`unzip -p $(find ~/.gradle/caches/modules-2 -name nrepl-1.8.0.jar | head -1) nrepl/middleware/session.clj`):
`session-exec` builds each `SessionThread` with `(classloader/dynamic-classloader)`, the `"clone"` and `"interrupt"`
ops (interrupt respawns the thread through `reset-state-holder`), and the `session` descriptor; `nrepl/util/classloader.clj`
(`dynamic-classloader` reuses the topmost `DynamicClassLoader` among the context class loader's parents, else makes a
new one); `nrepl/server.clj` (connections are handled on the `threading/handle-executor` pool, so the handling thread's
context class loader is whatever the thread that created the pool thread had).

## Motivation (measured)

- Stage 11 report, Open question 1: nREPL's and CIDER's classes are compiled on the `clojure-nrepl` thread by
  `DynamicClassLoader`s parented on the one restricted `ScriptClassLoader`. `ScriptingSecurityManager` without the
  network switch grants no `SocketPermission` (`ScriptingSecurityManager.java:44-62`), so with "Permit network
  operations" off the server cannot accept. D-001's "Open risk" paragraph predicted this; D-001a decides the fix.
- The plugin has never been observed loading in the running app (`TODO_clojure.md` A3.1, the open preflight): stage 11's
  Deploy gate could list jars but not show bundle resolution (Deviation 8). On 2026-12-02 the JFX spike started this
  fork's source build (`BIN/freeplane.sh -U<throwaway profile>`) on this Mac under JDK 21 and recorded a JSON result
  from inside the app with `org.freeplane.plugin.script.InternationalizedSecurityManager` installed
  (`BIN/freeplane.sh:206` adds `-Djava.security.manager=allow` for Java 18+). An automated in-app check is therefore
  possible, and the charter makes it a gate.

## The change

### 1. Two loaders in `ClojureNreplService.startServer()`

a. `serverLoader = ScriptClassLoader.createClassLoader(pluginLoader)`, then
   `serverLoader.applyPermissions(ScriptingPermissions.getPermissiveScriptingPermissions())`. Make it the thread's
   context class loader before `ClojureUserNamespace.get()`, the `require`s and `start-server`, so `freeplane.repl`,
   `freeplane.repl.middleware`, `nrepl.*` and `cider.*` all compile under it.
b. `sessionLoader = ScriptClassLoader.createClassLoader(pluginLoader)`, restricted:
   `sessionLoader.applyPermissions(permissionSource.current())` once at start, and `*refresh-permissions*` keeps
   applying `permissionSource.current()` to it before every eval/load-file, as today.
c. Bind a new var `freeplane.repl.middleware/*session-class-loader*` to `sessionLoader` (`bindRoot`, like
   `*refresh-permissions*`) before `start-server`.
d. `scriptClassLoader()` keeps returning the **session** loader (tests 8 and 9 keep their meaning); add
   `serverClassLoader()`. Nothing else in the class changes its behaviour: the log lines, the port file, `stop()`,
   the EDT rule and the failure path stay as they are.

### 2. The middleware forces the session loader for every message

`wrap-permissions` wraps **every** message, not only eval/load-file:

```clojure
(let [thread (Thread/currentThread) previous (.getContextClassLoader thread)]
  (try (.setContextClassLoader thread session-loader)
       (handler message)
       (finally (.setContextClassLoader thread previous))))
```

so `clone` creates its `SessionThread` with a fresh `DynamicClassLoader` parented on the session loader (the session
loader's parent chain holds no `DynamicClassLoader`), and `interrupt`'s respawned thread gets the same, whichever
pool thread handles the message. eval and load-file additionally call the refresh first, exactly as now, with the
existing refusal when `*refresh-permissions*` is nil. When `*session-class-loader*` is nil, refuse `clone`, `eval` and
`load-file` with the same response shape as the existing refusal (the text names the var); pass every other op through
unchanged. Add `#'nrepl.middleware.session/session` to the descriptor's `:expects` so this middleware sits outside the
session middleware. The `:require` list of the namespace grows by `nrepl.middleware.session`.

Why forcing is necessary and not a nicety: `dynamic-classloader` reuses the topmost `DynamicClassLoader` it finds above
the context loader. On a pool thread that inherited the start thread's context loader, that is the loader `require`
made under the server loader, and the session would silently be permissive.

### 3. Tests

JUnit, Java 8, in `ClojureNreplServiceTest.java`. You may add test methods and use `serverClassLoader()`; existing
test methods and the helpers stay as they are (add new helpers if you need them). Use this probe, which finds the first
`ScriptClassLoader` above a class's defining loader and returns its identity hash:

```clojure
(loop [l (.getClassLoader (class X))]
  (cond (nil? l) nil
        (instance? org.freeplane.plugin.script.ScriptClassLoader l) (System/identityHashCode l)
        :else (recur (.getParent l))))
```

- T1 `theServerLoaderIsPermissiveAndTheSessionLoaderIsNot`: with the stub's file-read flag false and the service
  started, `serverClassLoader().implies(new FilePermission("/x", "read"))` is true and `scriptClassLoader().implies(...)`
  is false.
- T2 `nreplsOwnClassesDescendFromTheServerLoader`: the probe with `X = nrepl.server/start-server`, evaluated in a
  session, equals `System.identityHashCode(service.serverClassLoader())`.
- T3 `sessionCompiledClassesDescendFromTheSessionLoader`: the probe with `X = (fn [])` equals
  `System.identityHashCode(service.scriptClassLoader())` and differs from the server loader's.
- T4 `afterAnInterruptTheSessionStillCompilesUnderTheSessionLoader`: clone a session, send
  `{:op "interrupt" :session id}` for it, then run T3's probe in that same session with the same expectation.
- T5, `clojure.test`, in `middleware_test.clj`: with `*session-class-loader*` bound to a
  `(java.net.URLClassLoader. (make-array java.net.URL 0))`, the wrapped handler observes that loader as the thread's
  context class loader for `"describe"` and for `"clone"`, and the previous loader is restored afterwards, including
  when the handler throws; with it nil, `"clone"` is refused through the transport and `"describe"` reaches the
  handler. Register nothing new in `ClojureTestRunner` unless the namespace list needs it.

### 4. The in-app acceptance: `freeplane_plugin_clojure/acceptance/nrepl_in_app.py`

New directory, Python 3.9+ standard library only (write the bencode encoder/decoder yourself; nREPL's framing is
bencode over TCP, one dictionary per message, responses carry `status` lists and `value`/`err`/`ex` strings), not wired
into Gradle. Usage: `python3 freeplane_plugin_clojure/acceptance/nrepl_in_app.py --bin BIN --out build/acceptance`.
It runs two scenarios, each in a fresh throwaway profile under `tempfile.mkdtemp()`:

| scenario | `auto.properties` switches | cider |
|---|---|---|
| `restricted` | all four `execute_scripts_without_{file,write,network,exec}_restriction=false` | `clojure_nrepl_cider_middleware=false` |
| `file-read` | `execute_scripts_without_file_restriction=true`, the other three false | `clojure_nrepl_cider_middleware=true` |

Both also set `clojure_nrepl_enabled=true`, `clojure_nrepl_port=0` (ephemeral; the port file carries the bound port) and
`execute_scripts_without_asking=true`. The file is `<profile>/1.12.x/auto.properties` (`Compat.CURRENT_VERSION_DIR` is
`/1.12.x`; `ApplicationResourceController.getUserPreferencesFile`); the port file is `<profile>/1.12.x/nrepl-port`
(`getFreeplaneUserDirectory()` returns the same directory). Start `<bin>/freeplane.sh -U<profile>` with
`JAVA_HOME=$J` and `JAVA_OPTS=-Dorg.freeplane.nosplash=true`, stdout and stderr to `<out>/<scenario>/freeplane.log`.

Per scenario, in order, each with its own result entry: the port file appears within 120 s; TCP connect to
127.0.0.1:<port>; `clone` yields a session id; `(+ 1 2)` yields value `"3"`; the T3 probe for `(fn [])` yields an
integer; `(.getName (class (.getContextClassLoader (Thread/currentThread))))` is recorded;
`(slurp "/etc/hosts")`: in `restricted` the response has no `value` and its `err` or `ex` or `root-ex` text contains
`AccessControlException` or `access denied`, in `file-read` the value is a non-empty string; `describe` lists
`complete` among the ops iff cider is on; `freeplane.log` contains the `Clojure nREPL server on 127.0.0.1:` line (record
it) and the `java.version` the app reports (`(System/getProperty "java.version")` is fine in `file-read`; in
`restricted` it may be denied, record either way). Then terminate: SIGTERM, 10 s, SIGKILL. Whole scenario bounded at
240 s; on timeout, kill and record what was reached. Write `<out>/result.json` with every check (`ok`, observed value,
and the raw response when a check fails) and exit 0 iff every check in both scenarios passed. Keep the profiles on
failure, delete them on success, and say in the report where they are.

A short `acceptance/README.md` (how to run it, what each check proves, that it opens a Freeplane window).

### 5. Documentation

`freeplane_plugin_clojure/README.md`, "Live REPL" section only: one paragraph on the two loaders (what the REPL user
notices: nothing, except that the server now starts with every switch off) and one on running the acceptance.
D-001a is already written; `TODO_clojure.md` and `docs/DECISIONS.md` are not yours.

## Allowed files

- `freeplane_plugin_clojure/src/main/java/org/freeplane/plugin/clojure/ClojureNreplService.java`
- `freeplane_plugin_clojure/src/main/resources/freeplane/repl/middleware.clj`
- `freeplane_plugin_clojure/src/test/java/org/freeplane/plugin/clojure/ClojureNreplServiceTest.java` (additions only)
- `freeplane_plugin_clojure/src/test/resources/freeplane/repl/middleware_test.clj` (additions only)
- `freeplane_plugin_clojure/acceptance/nrepl_in_app.py` and `freeplane_plugin_clojure/acceptance/README.md` (new)
- `freeplane_plugin_clojure/README.md` (the Live REPL section only)
- `docs/stages/stage-12-REPORT.md` (new)

Not yours: anything under `freeplane_plugin_script`, `Activator.java`, `NreplSettings.java`, `PermissionSource.java`,
`ClojureUserNamespace.java`, `repl.clj`, `ClojureTestRunner.java` (unless T5 needs a namespace registered; then say so),
every `build.gradle`, `TODO_clojure.md`, `docs/DECISIONS.md`, `docs/stages/README.md`.

## Unspecified behaviour you must decide and disclose

- Whether `close` and `ls-sessions` pass through or are refused while `*session-class-loader*` is nil.
- What the middleware does when the thread's previous context class loader is null.
- How the acceptance tells "Freeplane never came up" from "it came up and the server did not start" (log patterns).
- The exact `err`/`ex` field the restricted `slurp` denial arrives in, and how the check accepts it.
- Whether the acceptance waits for the port file by polling interval or filesystem event, and the interval.

## Definition of Done

- Compile and Tests gates pass on the Mac preamble. Baseline first on your unmodified base (`cleanTest`, then the stage
  11 command), final after; report the Clojure plugin XML total **and** the runner's per-namespace line, and the script
  plugin's XML total (untouched by you, so still what the baseline shows). The enforcement test from stage 11 still skips.
- Java 8 API gate clean for the Java you wrote.
- Deploy gate: `${=G} build -x test` in your worktree succeeds and produces `BIN/freeplane.sh` and
  `BIN/plugins/org.freeplane.plugin.clojure/lib/` with the nrepl and cider-nrepl jars. Paste that listing and the
  `Bundle-ClassPath` line(s) of `BIN/plugins/org.freeplane.plugin.clojure/META-INF/MANIFEST.MF`. Record the wall time.
  If `build -x test` fails in a module you may not touch, retry once after `${=G} --stop`; a second failure is Blocked.
- `${=G} --stop`, then the acceptance: `python3 freeplane_plugin_clojure/acceptance/nrepl_in_app.py --bin BIN --out
  build/acceptance`. Paste `result.json` and both scenarios' `Clojure nREPL server` log lines into the report. A
  non-zero exit is **not** by itself Blocked: the observation is a deliverable. Commit with the failing `result.json`
  in the report, the relevant `AccessControlException` stack (or the `failed at <step>` line) from `freeplane.log`,
  and your reading of which loader the denied frame belonged to.
- `git grep -n getPermissiveScriptingPermissions -- freeplane_plugin_clojure` hits `ClojureNreplService.java` once plus
  tests. No new dependency; `freeplane_plugin_clojure/build.gradle` unchanged.
- `git diff <base> --stat` lists only allowed files.

## Commit

One commit on branch `stage-12`, message exactly:

`Run nREPL's own code under a permissive script class loader and REPL sessions under the restricted one`

The body ends with a `Co-Authored-By: <the model you run on> <noreply@anthropic.com>` line. Use
`git -c commit.gpgsign=false commit`. Do not push.

## Report (`docs/stages/stage-12-REPORT.md`, same commit)

Sections: Summary; Files changed; Gate results (baseline and final, exact commands, JDK version, `build -x test` wall
time and, if any, the failing task); Acceptance (`result.json` for both scenarios, the log lines, the loader class names
observed, where the profiles are); Decisions on unspecified behaviour; Deviations (numbered, including the boring ones);
Open questions; **Manual acceptance (for the coordinator and user, not run by you)**: the stage 11 list unchanged, plus:
with all four Scripting switches off, `cider-connect-clj` connects and `(+ 1 2)` evaluates; with them off,
`(slurp "/etc/hosts")` is denied; after switching file read on, it succeeds without a restart.

## Blocked protocol

Stop, commit only the report with a `BLOCKED` section (exact output, the decision you need), if: T2 or T3 shows that
nREPL's classes or session classes do not descend from the loaders D-001a describes and nREPL's source does not explain
why (that is a design finding, not something to patch around); `build -x test` fails twice in a module outside your
allow-list; Freeplane does not start at all from your BIN in both scenarios within 120 s with no `Clojure` line in either
log (paste the first and last 40 lines of a log); or any change outside the allow-list is required. Do not add
`doPrivileged` anywhere (D-001a reserves that decision for the coordinator), do not weaken a check to pass, do not vendor
or pin dependencies. Return the report text as your final message.
