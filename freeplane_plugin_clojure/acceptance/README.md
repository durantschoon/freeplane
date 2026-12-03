# In-app acceptance for the Clojure nREPL server

`nrepl_in_app.py` starts the real Freeplane build (`BIN/freeplane.sh`, with its
`SecurityManager` and `freeplane.policy`) and checks the nREPL server from the
outside, over TCP, with a small bencode client. Python 3.9+, standard library
only. Not wired into Gradle.

```
./gradlew build -x test            # produces BIN/
python3 freeplane_plugin_clojure/acceptance/nrepl_in_app.py --bin BIN --out build/acceptance
```

It **opens a Freeplane window** for each scenario and closes it again (SIGTERM,
then SIGKILL after 10 s). Each scenario is bounded at 240 s. Exit status 0 iff
every check passed; the details are in `<out>/result.json`, the application
output in `<out>/<scenario>/freeplane.log`. The throwaway profiles (under the
system temp directory) are deleted when everything passed and kept, with their
paths printed and in `result.json`, when something failed.

## Scenarios

| scenario | Scripting switches | CIDER middleware |
|---|---|---|
| `restricted` | all four off | off |
| `file-read` | file read on, the other three off | on |

Both write `clojure_nrepl_enabled=true`, `clojure_nrepl_port=0` and
`execute_scripts_without_asking=true` to `<profile>/1.12.x/auto.properties`.

## Checks and what they prove

| check | proves |
|---|---|
| port file appears within 120 s | the plugin loaded in the OSGi app and the server bound a socket. If not, the log is read to tell "Freeplane never came up" (no output) from "the server did not start" (`Clojure nREPL server failed at ...` / `not started`) |
| TCP connect | the server accepts under the installed `SecurityManager`, also with network off (nREPL's code runs under the permissive server loader) |
| `clone` yields a session id | sessions can be created |
| `(+ 1 2)` is `3` | session code can be compiled and run under the restricted loader |
| `(fn [])` probe yields an integer | session classes have a `ScriptClassLoader` above them |
| context class loader name | recorded only (a session's loader is a `DynamicClassLoader`) |
| `(slurp "/etc/hosts")` | `restricted`: denied (`AccessControlException` or `access denied` in `err`/`ex`/`root-ex`); `file-read`: returns the file |
| `describe` lists `complete` iff CIDER is on | the CIDER middleware preference is honoured |
| `complete` for `ma` in `user` (`file-read` only) | CIDER's completion works under the installed policy |
| `java.version` | recorded only, from the session and from the log |
| log has `Clojure nREPL server on 127.0.0.1:` | the plugin's log line, recorded |
