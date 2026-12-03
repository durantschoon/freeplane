# Stage 12 report: nREPL's own code under a permissive loader, sessions under the restricted one, proven in the running app

Branch `stage-12`. Base `6d1a36f8c0` (prompt), then `cdaf838dad` (coordinator merge of `clojure-plugin` carrying
`a83c121b9a`, the translation-key fix, on top of my BLOCKED commit `700d726fee`). Executor: Claude Opus 5.5 on this Mac
(minius), JDK 21.0.9 (`~/.sdkman/candidates/java/current`, Oracle GraalVM 21.0.9+7.1), Python 3.12.0.

## Summary

`ClojureNreplService.startServer()` now makes two `ScriptClassLoader`s on the plugin loader: a *server loader* given
`ScriptingPermissions.getPermissiveScriptingPermissions()` (the start thread's context loader while `freeplane.repl`,
`freeplane.repl.middleware`, `nrepl.*` and `cider.*` are required and the server is started), and a restricted *session
loader* (`permissionSource.current()` at start, refreshed before every eval/load-file). `scriptClassLoader()` still returns
the session loader; `serverClassLoader()` is new. `freeplane.repl.middleware/*session-class-loader*` is bound to the session
loader, and `wrap-permissions` now wraps every message, making that loader the handling thread's context class loader
(restored in `finally`), so `clone` and `interrupt` create session threads with a fresh `DynamicClassLoader` on it. The
middleware `:expects` `nrepl.middleware.session/session`, so it sits outside the session middleware. With CIDER on, every
CIDER middleware namespace is required eagerly at start under the server loader (section 6, added by the coordinator).

In the running app, with the launcher's `SecurityManager` installed and **all four Scripting switches off**, the server
starts, accepts, clones, evaluates `(+ 1 2)`, and denies `(slurp "/etc/hosts")` with `AccessControlException`. With file
read on and CIDER on, slurp succeeds and `complete` returns 12 candidates for `ma`. `result.json`: every check passed in
both scenarios.

## Files changed

`ClojureNreplService.java`, `middleware.clj`, `ClojureNreplServiceTest.java` (additions), `middleware_test.clj`
(additions), new `acceptance/nrepl_in_app.py` and `acceptance/README.md`, `freeplane_plugin_clojure/README.md` (Live REPL
section only: two paragraphs plus a command block), this report. `build.gradle` unchanged; no new dependency.

## Gate results

Preamble: `J=~/.sdkman/candidates/java/current; export JAVA_HOME=$J PATH=$J/bin:$PATH;
G="./gradlew --max-workers=2 -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"`
(zsh `${=G}`). Needs probes: all three exit 0.

Compile + Tests command (baseline on unmodified `6d1a36f8c0`, final on the working tree over `cdaf838dad`):
`${=G} :freeplane_plugin_clojure:cleanTest :freeplane_plugin_script:cleanTest :freeplane_plugin_clojure:compileJava
:freeplane_plugin_clojure:compileTestJava :freeplane_plugin_clojure:test :freeplane_plugin_script:test`

| | Baseline | Final |
|---|---|---|
| Compile / Tests build | BUILD SUCCESSFUL (24 s) | BUILD SUCCESSFUL (16 s) |
| Clojure plugin XML total (after cleanTest) | 76, 1 skipped, 0 fail, 0 error | 81, 1 skipped, 0 fail, 0 error |
| Clojure runner line | `test-main: 3; fences-test: 13; script-test: 14; freeplane.repl-test: 4; freeplane.repl.middleware-test: 3` (37) | `test-main: 3; fences-test: 13; script-test: 14; freeplane.repl-test: 4; freeplane.repl.middleware-test: 7` (41), 0 failures, 0 errors |
| Script plugin XML total | 104, 0 fail | 104, 0 fail |
| Skipped | `securityManagerDeniesFileReadUnlessThePreferencePermitsIt` | same, still skips |

New JUnit tests (5): T1 `theServerLoaderIsPermissiveAndTheSessionLoaderIsNot`, T2 `nreplsOwnClassesDescendFromTheServerLoader`,
T3 `sessionCompiledClassesDescendFromTheSessionLoader`, T4 `afterAnInterruptTheSessionStillCompilesUnderTheSessionLoader`,
T6 `ciderMiddlewareNamespacesAreLoadedAtStartUnderTheServerLoader`. New `clojure.test` (4, T5) in `middleware_test.clj`.

Java 8 API gate: added Java lines grepped for `readString|List.of|Set.of|Map.of|var |isBlank|.strip(|.repeat(|writeString`:
no hits. `git grep -n getPermissiveScriptingPermissions -- freeplane_plugin_clojure`: `ClojureNreplService.java:87` once,
plus three pre-existing calls in `src/test/java/org/freeplane/plugin/script/ClojureGenericScriptTest.java`.

Deploy gate, `${=G} build -x test`:
- First attempt (base `6d1a36f8c0`): failed twice in `:freeplane:check_translation` (`Resources_en.properties requires
  formatting`; stage 11's keys out of sort order) -> BLOCKED, commit `700d726fee`.
- After the coordinator's fix `a83c121b9a` merged as `cdaf838dad`: **BUILD SUCCESSFUL in 13s**, wall 13 s
  (124 actionable tasks: 96 executed, 28 up-to-date). No failing task.

`ls BIN/plugins/org.freeplane.plugin.clojure/lib/`:
```
cider-nrepl-0.64.1.jar  clj-reload-1.0.0.jar  clojure-1.12.2.jar  compliment-0.8.2.jar  core.specs.alpha-0.4.74.jar
logjam-0.3.0.jar  nrepl-1.8.0.jar  orchard-0.48.0.jar  plugin-1.13.4.jar  spec.alpha-0.5.238.jar  suitable-0.8.0.jar
```
`BIN/plugins/org.freeplane.plugin.clojure/META-INF/MANIFEST.MF`:
```
Bundle-ClassPath: .,lib/plugin-1.13.4.jar,lib/clojure-1.12.2.jar,lib/c
 ider-nrepl-0.64.1.jar,lib/nrepl-1.8.0.jar,lib/spec.alpha-0.5.238.jar,
 lib/core.specs.alpha-0.4.74.jar,lib/logjam-0.3.0.jar,lib/orchard-0.48
 .0.jar,lib/clj-reload-1.0.0.jar,lib/suitable-0.8.0.jar,lib/compliment
 -0.8.2.jar
```
`BIN/freeplane.sh` present (7536 bytes, executable).

Mutation evidence (reverted): with the middleware's `.setContextClassLoader thread loader` replaced by `(identity loader)`,
T3 and T4 fail (`expected: "472942275" but was: "1114305917"`, the "was" being the first service's permissive server
loader). With `requireCiderMiddlewareNamespaces` removed, T6 fails (`find-ns` gives `false`).

Section 6 startup cost, T6 run alone in a fresh test JVM (`--tests '*ciderMiddlewareNamespacesAre*'`), `start()` wall time:
with eager load 3377 ms and 3259 ms; without it (mutation) 1419 ms and 1838 ms. So the eager load adds about 1.4-2 s.
In the app (`freeplane.log` timestamps, `requesting mode: MindMap` to the server line): `restricted` (no CIDER) 8:22:30 ->
8:22:32, `file-read` (CIDER, eager) 8:22:35 -> 8:22:39. In the full suite T6 prints 2-4 ms because earlier tests loaded
CIDER already.

## Acceptance

`${=G} --stop` (1 daemon stopped), then `python3 freeplane_plugin_clojure/acceptance/nrepl_in_app.py --bin BIN --out
build/acceptance`: **exit 0**. Log lines:

- restricted: `INFO: Clojure nREPL server on 127.0.0.1:53878`
- file-read: `INFO: Clojure nREPL server on 127.0.0.1:53881 with CIDER middleware`

Both logs show `System::setSecurityManager has been called by org.freeplane.launcher.Launcher` and by
`org.freeplane.plugin.script.ScriptingRegistration`, i.e. the policy was live. App-reported Java: `java_version = 21.0.9;
os_name = Mac OS X; os_version = 27.2.1` (log) and `"21.0.9"` (evaluated in both scenarios; the restricted read of
`java.version` was not denied). Context class loader observed in sessions: `clojure.lang.DynamicClassLoader` in both.
No `CIDER middleware ... not loaded at start` warning in either log (all CIDER namespaces loaded in the app).
Profiles were `/tmp/freeplane-nrepl-restricted-7607no1a` and `/tmp/freeplane-nrepl-file-read-fo9__dx8`; deleted because
everything passed. Logs remain at `build/acceptance/<scenario>/freeplane.log` in the worktree (gitignored).

`result.json`:
```json
{
  "passed": true,
  "profiles_kept": false,
  "scenarios": {
    "restricted": {
      "profile": "/tmp/freeplane-nrepl-restricted-7607no1a",
      "log": "/Users/durant/Repos/others/freeplane/.claude/worktrees/stage-12/build/acceptance/restricted/freeplane.log",
      "reached": "java.version is recorded",
      "passed": true,
      "cider_namespaces_not_loaded": [],
      "checks": [
        {
          "check": "port file appears within 120 s",
          "ok": true,
          "observed": 53878
        },
        {
          "check": "TCP connect to 127.0.0.1:53878",
          "ok": true,
          "observed": "connected"
        },
        {
          "check": "clone yields a session id",
          "ok": true,
          "observed": "5366e15f-0b67-40c3-be84-02208b4a28a3"
        },
        {
          "check": "(+ 1 2) yields \"3\"",
          "ok": true,
          "observed": [
            "3"
          ]
        },
        {
          "check": "(fn []) probe yields a ScriptClassLoader identity hash",
          "ok": true,
          "observed": "613829542"
        },
        {
          "check": "context class loader class name is recorded",
          "ok": true,
          "observed": "\"clojure.lang.DynamicClassLoader\""
        },
        {
          "check": "(slurp \"/etc/hosts\") is denied",
          "ok": true,
          "observed": {
            "value": [],
            "ex": "class java.lang.SecurityException",
            "root-ex": "class java.security.AccessControlException"
          }
        },
        {
          "check": "describe lists complete iff cider is off",
          "ok": true,
          "observed": "complete absent"
        },
        {
          "check": "java.version is recorded",
          "ok": true,
          "observed": "\"21.0.9\""
        },
        {
          "check": "freeplane.log has the Clojure nREPL server line",
          "ok": true,
          "observed": "Clojure nREPL server on 127.0.0.1:53878"
        },
        {
          "check": "freeplane.log java version lines (recorded, not judged)",
          "ok": true,
          "observed": [
            "java_version = 21.0.9; os_name = Mac OS X; os_version = 27.2.1"
          ]
        }
      ]
    },
    "file-read": {
      "profile": "/tmp/freeplane-nrepl-file-read-fo9__dx8",
      "log": "/Users/durant/Repos/others/freeplane/.claude/worktrees/stage-12/build/acceptance/file-read/freeplane.log",
      "reached": "java.version is recorded",
      "passed": true,
      "cider_namespaces_not_loaded": [],
      "checks": [
        {
          "check": "port file appears within 120 s",
          "ok": true,
          "observed": 53881
        },
        {
          "check": "TCP connect to 127.0.0.1:53881",
          "ok": true,
          "observed": "connected"
        },
        {
          "check": "clone yields a session id",
          "ok": true,
          "observed": "ec7f59f8-8263-4300-85af-e74bbb0f9f79"
        },
        {
          "check": "(+ 1 2) yields \"3\"",
          "ok": true,
          "observed": [
            "3"
          ]
        },
        {
          "check": "(fn []) probe yields a ScriptClassLoader identity hash",
          "ok": true,
          "observed": "427318730"
        },
        {
          "check": "context class loader class name is recorded",
          "ok": true,
          "observed": "\"clojure.lang.DynamicClassLoader\""
        },
        {
          "check": "(slurp \"/etc/hosts\") succeeds",
          "ok": true,
          "observed": "\"##\\n# Host Database\\n#\\n# localhost is used to configure the loopback interface"
        },
        {
          "check": "describe lists complete iff cider is on",
          "ok": true,
          "observed": "complete listed"
        },
        {
          "check": "complete for \"ma\" in user is non-empty",
          "ok": true,
          "observed": "12 completions, first ['map', 'max', 'map?']"
        },
        {
          "check": "java.version is recorded",
          "ok": true,
          "observed": "\"21.0.9\""
        },
        {
          "check": "freeplane.log has the Clojure nREPL server line",
          "ok": true,
          "observed": "Clojure nREPL server on 127.0.0.1:53881 with CIDER middleware"
        },
        {
          "check": "freeplane.log java version lines (recorded, not judged)",
          "ok": true,
          "observed": [
            "java_version = 21.0.9; os_name = Mac OS X; os_version = 27.2.1"
          ]
        }
      ]
    }
  }
}
```

## Decisions on unspecified behaviour

1. While `*session-class-loader*` is nil, `close`, `ls-sessions`, `interrupt`, `describe` and every op other than
   clone/eval/load-file pass through unchanged (interrupt cannot respawn then: eval is refused, so nothing runs).
2. A null previous context class loader is restored as null; tested.
3. For eval/load-file the `*refresh-permissions*` check runs first, with stage 11's refusal text unchanged; then the
   `*session-class-loader*` check, `:err` = `freeplane.repl.middleware/*session-class-loader* is not set: REPL sessions
   cannot be confined to the restricted class loader, so this <op> was refused.` Both also print one line to `*err*`.
   The refresh runs inside the context-loader switch, right before the handler.
4. "Never came up" vs "server did not start": while waiting for the port file the script watches the process; on exit it
   reports the status. After 120 s without a port file it reads `freeplane.log`: a `Clojure nREPL server (failed at ...|
   not started...|is still starting...)` line means the app came up and the server did not; any other output means
   running without a Clojure line; an empty log means Freeplane never came up.
5. Denial field: the check concatenates `err`, `ex` and `root-ex` and accepts `AccessControlException` or `access denied`,
   with no `value`. Observed: `ex` = `class java.lang.SecurityException`, `root-ex` = `class java.security.AccessControlException`.
6. Port file: polled every 0.5 s (no filesystem events in the standard library), up to 120 s.
7. "context class loader name" and "java.version" checks pass when the eval answers `done`; the value or the error is
   recorded. A second log entry records the `java_version` lines from `freeplane.log` without judging them.
8. Eager CIDER load (section 6): each `cider.nrepl/cider-middleware` symbol's name `wrap-<x>` maps to
   `cider.nrepl.middleware.<x>`, `wrap-tracker` to `track-state` (`ClojureNreplService.ciderMiddlewareNamespace`, package
   visible, static). A failure logs WARN `Clojure nREPL: CIDER middleware <symbol> not loaded at start: <message>` and the
   start continues. This adds one log line form; the existing lines are unchanged.
9. Processes: `freeplane.sh` is started in its own session; termination signals the process group (SIGTERM, 10 s,
   SIGKILL). The JVM's `JAVA_HOME` is the caller's `JAVA_HOME`, falling back to `~/.sdkman/candidates/java/current`.

## Deviations

1. The first attempt BLOCKED on the Deploy gate: `build -x test` failed twice in `:freeplane:check_translation` because
   stage 11 (`49efe86578`) inserted the nREPL preference keys out of sort order. Report-only commit `700d726fee`. The
   coordinator fixed it on `clojure-plugin` in `a83c121b9a` and merged it into `stage-12` (`cdaf838dad`); this commit sits
   on top. Not amended.
2. T2 (accepted by the coordinator): Clojure loads `nrepl.server` once per JVM, so in the suite its classes descend from
   the first started service's server loader. T2 records every service's server loader (new `@After`), asserts the probe
   matches one that `implies(AllPermission)` and is not this service's session loader, and asserts identity with this
   service's `serverClassLoader()` when it is the first service in the JVM. The literal form failed in the suite
   (`expected: "945917681" but was: "144992379"`) and passed alone. T6 uses the same pattern.
3. `use-fixtures :each` in `middleware_test.clj` (accepted) binds an empty `URLClassLoader` as `*session-class-loader*`,
   because the existing `wrap-permissions-refreshes-only-for-eval-and-load-file` sends eval with no loader bound and would
   be refused under the new rule; it passed before only because a service had `bindRoot`ed the var.
4. T4 (accepted) starts `(Thread/sleep 60000)` with id `long-running` and retries `interrupt` every 50 ms (up to 100 times)
   until the answer is not `session-idle`: interrupting an idle session does not replace the thread.
5. T5 (accepted) is four `deftest`s: describe and clone see the loader; restore after a throw; restore of a null loader;
   with the loader nil, clone/eval/load-file are refused and describe passes.
6. `${=G} --stop` ran before the second blocked build attempt and before the acceptance (1 daemon each time); the
   coordinator confirmed no other executor was running.
7. Section 6 (eager CIDER load + T6) and the acceptance's `complete` check were added by the coordinator mid-stage.
8. The acceptance adds two fields beyond the specified checks: `cider_namespaces_not_loaded` per scenario (WARN lines from
   decision 8) and the recorded `freeplane.log` java-version entry (always `ok`).
9. The acceptance README and the Live REPL paragraphs say "about two seconds" for the eager CIDER load, from the
   measurements above.
10. Extra Gradle runs beyond the gates: two mutation runs, T2 alone, T6 alone four times.

## Open questions

1. Ephemeral (session-less) evals run on `nrepl.middleware.session/ephemeral-executor`, a JVM-wide pool whose thread
   factory captures `(dynamic-classloader)` when it is first used. In the app that happens inside the middleware, so it is
   `DynamicClassLoader(session loader)`; after a stop/start in the same JVM it stays the old session loader, which is no
   longer refreshed. Same JVM-wide-root caveat for `*refresh-permissions*` / `*session-class-loader*`. The existing
   `replSessionsInheritTheScriptClassLoader` evaluates without a session and only asserts *some* `ScriptClassLoader`, so it
   cannot tell. No code change in this stage (coordinator).
2. CIDER code paths that `requiring-resolve` namespaces outside `cider-middleware` (orchard, compliment sources, etc.)
   on first use would still compile under the session loader. The `complete` check passed only with file read on;
   with every switch off and CIDER on (not an acceptance scenario) it is unmeasured; the manual acceptance covers it.
3. `(System/getProperty "java.version")` was allowed in `restricted`; the baseline policy evidently grants that property
   read, so "the restricted set grants no PropertyPermission" does not mean session code cannot read standard properties.
4. The test-JVM loader topology (namespaces loaded once, by the first service) means future tests that rely on
   per-service loaders need the T2 pattern or a fresh JVM.

## Manual acceptance (for the coordinator and user, not run by you)

Stage 11's list, unchanged: start Freeplane with `clojure_nrepl_enabled=true`, confirm the log line and the port file,
`M-x cider-connect-clj` from Spacemacs, evaluate `(fp/text (repl/current-node))` on a selected node, then run a
`repl/transaction!` that sets an attribute and undo it with one Ctrl+Z; with "Permit file/read operations" off,
`(slurp "/etc/hosts")` fails with a security error, and succeeds after turning it on with no restart; with "Script
execution enabled" set to No and a restart, the log shows the not-started line and the port file is absent; repeat the
connection with the middleware on and confirm completion works in the CIDER buffer.

Plus: with all four Scripting switches off, `cider-connect-clj` connects and `(+ 1 2)` evaluates; with them off,
`(slurp "/etc/hosts")` is denied; after switching file read on, it succeeds without a restart.

## `git diff cdaf838dad --stat` (this commit; plus this report, rewritten)

```
 freeplane_plugin_clojure/README.md                 |  23 ++
 freeplane_plugin_clojure/acceptance/README.md      |  44 +++
 .../acceptance/nrepl_in_app.py                     | 416 +++++++++++++++++++++
 .../plugin/clojure/ClojureNreplService.java        |  38 +-
 .../main/resources/freeplane/repl/middleware.clj   |  88 ++++-
 .../plugin/clojure/ClojureNreplServiceTest.java    | 161 ++++++++
 .../resources/freeplane/repl/middleware_test.clj   |  84 +++++
 7 files changed, 832 insertions(+), 22 deletions(-)
```

`cdaf838dad` itself differs from the prompt's base `6d1a36f8c0` by the blocked report and `a83c121b9a`
(`Resources_en.properties`, 4 lines moved).
