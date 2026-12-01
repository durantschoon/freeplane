# Stage 11 report: preference-gated nREPL server with optional CIDER middleware

Branch `stage-11`, base `d501ffd2ff`. Executor ran on this Mac (minius), JDK 21.0.9 (`~/.sdkman/candidates/java/current`).

## Summary

Added an nREPL server to the Clojure plugin, off by default, gated by three preferences, bound to 127.0.0.1, started on a
`clojure-nrepl` thread whose context class loader is a `ScriptClassLoader` (parent: the plugin bundle loader). A
`freeplane.repl/wrap-permissions` middleware applies the Scripting page's permission set to that loader before every
`eval` and `load-file`. `ScriptClassLoader` gained `createClassLoader(ClassLoader)` and `applyPermissions(ScriptingPermissions)`.
New `freeplane.repl` namespace (`controller`, `current-node`, `selected-nodes`, `on-edt`, `transaction!`, middleware),
aliased `repl` in `user`. Activator registers the mode-controller extension (defaults, preferences panel, start).
README has a "Live REPL" section (43 lines). All gates pass; the enforcement test (item 6.10) skips on this JDK.

## Files changed

See the `git diff --stat` below. Nothing outside the allow-list except `ActivatorTest.java` (Deviation 1).

## Gate results

Preamble used (replaces the Guix one in `docs/stages/README.md`, per the launch message):

```
J=~/.sdkman/candidates/java/current
export JAVA_HOME=$J PATH=$J/bin:$PATH
G="./gradlew --max-workers=2 -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"
```

Needs probes: `curl -sI https://repo.clojars.org/ | head -1` printed `HTTP/1.1 200 OK`;
`java -version 2>&1 | grep -q '"21'` exit 0 (`java version "21.0.9" 2025-10-21 LTS`).

Command for Compile and Tests, same at baseline (`d501ffd2ff`, before any edit) and final:

```
$G :freeplane_plugin_clojure:cleanTest :freeplane_plugin_script:cleanTest \
   :freeplane_plugin_clojure:compileJava :freeplane_plugin_clojure:compileTestJava \
   :freeplane_plugin_clojure:test :freeplane_plugin_script:test
```

| | Baseline | Final |
|---|---|---|
| Compile | BUILD SUCCESSFUL | BUILD SUCCESSFUL |
| Tests build | BUILD SUCCESSFUL | BUILD SUCCESSFUL |
| Clojure plugin, XML total (after cleanTest) | 56 tests, 0 skipped, 0 fail | 75 tests, 1 skipped, 0 fail, 0 error |
| Clojure runner line | `test-main: 3; fences-test: 13; script-test: 14` (30 `clojure.test` tests) | `test-main: 3; fences-test: 13; script-test: 14; freeplane.repl-test: 5` (35 tests), 0 failures, 0 errors |
| Script plugin, XML total | 99, 0 fail | 104, 0 fail (99 existing + 5 new `ScriptClassLoaderTest`) |

Counts come from `build/test-results/test/*.xml` summed per module after `cleanTest`.

The skipped test is `ClojureNreplServiceTest.securityManagerDeniesFileReadUnlessThePreferencePermitsIt` (item 6.10): the
JDK refuses `System.setSecurityManager` without `-Djava.security.manager=allow` (and entirely on 24+). See Deviation 5 for
the attempt with `allow`.

Dependency versions resolved (`:freeplane_plugin_clojure:dependencies --configuration lib`):
`org.clojure:clojure:1.12.2` (spec.alpha 0.5.238, core.specs.alpha 0.4.74), `nrepl:nrepl:1.8.0`,
`cider:cider-nrepl:0.64.1` (mx.cider:logjam 0.3.0, cider:orchard 0.48.0, io.github.tonsky:clj-reload 1.0.0,
org.rksm:suitable 0.8.0, compliment:compliment 0.8.2, nrepl 1.7.0 -> 1.8.0). Clojars `maven-metadata.xml` showed no newer release at run time.

Deploy gate: `$G :freeplane_plugin_clojure:copyOSGiJars` BUILD SUCCESSFUL, then `ls -l BIN/plugins/org.freeplane.plugin.clojure/lib/`:

```
cider-nrepl-0.64.1.jar  clj-reload-1.0.0.jar  clojure-1.12.2.jar  compliment-0.8.2.jar
core.specs.alpha-0.4.74.jar  logjam-0.3.0.jar  nrepl-1.8.0.jar  orchard-0.48.0.jar
plugin-1.13.4.jar  spec.alpha-0.5.238.jar  suitable-0.8.0.jar
```

Highest class-file major version per jar (Python `zipfile`): cider-nrepl 52, nrepl 52, orchard 52, clojure 52,
spec.alpha 52, plugin 52; logjam, compliment, suitable, clj-reload, core.specs.alpha contain no classes. Nothing above 52.

Java 8 API gate: grep of every added/changed `.java` file for `readString|List.of|Set.of|Map.of|var |isBlank|.strip(|.repeat(|writeString`: no hits.

`ScriptingPermissions` references in the Clojure plugin: `grep -rn` finds them in `Activator.java`, `PermissionSource.java`,
`ClojureNreplServiceTest.java`, and the pre-existing `src/test/java/org/freeplane/plugin/script/ClojureGenericScriptTest.java`.
`ClojureNreplService.java` has none: it reaches permissions only via `PermissionSource.current()` and
`ScriptClassLoader.applyPermissions`. (`git grep` misses the new untracked files before commit.)

Script plugin diff: `git diff d501ffd2ff --stat -- freeplane_plugin_script` lists only `ScriptClassLoader.java` (+ new
`ScriptClassLoaderTest.java`). `GenericScript`, `ScriptingPermissions`, `ScriptingSecurityManager`, engine untouched.

## Decisions on unspecified behaviour

1. Second `start()` on a running service: silent no-op (tested by `aSecondStartOnARunningServiceIsANoOp`). A `start()` after a failed start tries again.
2. Bounded wait in `start()`: 60 s (`START_WAIT_SECONDS`). On expiry `start()` logs a WARN and returns; `isRunning()` is false until the thread publishes the server, then turns true. In the test JVM the CIDER handler loaded in well under a second warm; 60 s is a cold-JVM margin and also blocks Freeplane startup for at most that long.
3. Port file: written after the server is bound and before the log line. If the directory is not writable, a WARN names the file and the port, the server keeps running, and the INFO line `Clojure nREPL server on 127.0.0.1:<port>` still follows, so the user reads the port from the log.
4. Test 6 captures the severe line by adding a `java.util.logging.Handler` to `LogUtils.getLogger()` (logger `org.freeplane`) in `@Before` and removing it in `@After`.
5. `NreplSettings`: null or blank values are defaults; a non-`true` boolean string is false; the port string is trimmed.
6. `scriptExecutionSetting()` equal to `"false"` blocks the start; any other value (including null) starts it.
7. `stop()` is synchronized with `start()` and logs `Clojure nREPL server stopped`.
8. CIDER handler built as `cider-middleware` + `maybe-add-piggieback-mware-sym` (as `cider.nrepl/cider-nrepl-handler` does), resolved, plus `wrap-permissions`, applied to `nrepl.server/default-handler`.

## Deviations

1. `ActivatorTest.java` (existing test, not on the allow-list) edited. It asserted `verifyNoInteractions(context)`, which cannot hold once `Activator.start` registers the extension provider as the prompt requires. Renamed the method and changed the assertion to `verify(context).registerService(eq("org.freeplane.main.osgi.IModeControllerExtensionProvider"), any(), any())` plus `verifyNoMoreInteractions`. Coordinator: revert and decide if you disagree.
2. `ScriptClassLoaderTest` and the service tests set the script classpath through `ScriptResources.setClasspath` (reflection in the Clojure plugin test, direct call in the script plugin test, both guarded by a null check as existing tests do): `createClassLoader` throws NPE when it is unset. No production change.
3. Test 10 reaches the package-private `ScriptingPolicy.installRestrictingPolicy` by reflection (`setAccessible`), because no script-plugin test installs a policy and the class is package-private. It also installs a small base `Policy` (all permissions unless a `ScriptClassLoader` is in the domain's loader chain), standing in for `freeplane.policy`.
4. `freeplane.repl` requires `nrepl.middleware`, `nrepl.middleware.interruptible-eval` and `nrepl.middleware.load-file` at namespace load, and `ClojureUserNamespace` requires `freeplane.repl`: every Clojure script run now loads those nrepl namespaces even with the server off. Measured only by the test suite passing; not timed.
5. The enforcement test (6.10) never ran its body. I ran the class once with `JAVA_TOOL_OPTIONS=-Djava.security.manager=allow`: the test installed the manager, and the Gradle test worker then spun at 100 % CPU and never finished (killed after 10 minutes, no result recorded). So test 10's assertions are unvalidated; on the default JVM it skips. Do not run it with `allow` before someone looks at it.
6. `freeplane.repl/*refresh-permissions*` is `^:dynamic` so the unit test can `binding` it. `bindRoot` from the service works as specified. The var is a single JVM-wide root: with two services alive at once (test 4) the later one wins; harmless there, flagged for any future multi-server use.
7. Script plugin test count is 104, not 99: the prompt's Definition of Done says "99/99" but item 6 requires the new `ScriptClassLoaderTest` (5 tests). The 99 existing tests all pass.
8. The Deploy gate lists the jars but this checkout cannot show OSGi bundle resolution: `build/libs/plugin-1.13.4.jar` has a bare `Manifest-Version` manifest with no `Bundle-ClassPath` or `Import-Package`, so `A-nrepl-osgi-classload` is untested.

## Open questions

1. **Permission model vs. nREPL's own code (important).** nREPL and CIDER are source-only (Clojure) jars. When `require` compiles them on the `clojure-nrepl` thread, each class is defined by a `DynamicClassLoader` whose chain includes the `ScriptClassLoader`. Under the real SecurityManager, that makes nREPL's own code (binding the server socket, accepting connections, CIDER reading files and classpath) subject to the same `ScriptingPolicy` as user code. With "network" off the server may not even be able to bind or accept; with "file read" off CIDER may fail. A unit test cannot show this on JDK 21+. The prompt's D-001 "Open risk" paragraph anticipates this; the manual acceptance should try the server with all Scripting permissions off, then on. A likely fix is a `doPrivileged` shim or loading nREPL before the context loader is switched, but both change D-001's design, so I did not attempt them.
2. `ClojureUserNamespace`'s one-time initialisation now can run on the `clojure-nrepl` thread (first caller wins), so `freeplane.script` classes may be compiled under the REPL's `ScriptClassLoader` instead of a script's. Both take the same Scripting preferences, but it is a difference in loader topology worth checking in the running app (A3.1 preflight).
3. `docs/stages/README.md` still carries the Guix preamble; the launch message gave the Mac one. I did not edit it (not on the allow-list).
4. Enforcement test: see Deviation 5. A real validation needs either a build setting (`-Djava.security.manager=allow` on the test task, not on the allow-list) or the manual acceptance below.

## Manual acceptance (for the coordinator and user, not run by you)

Start Freeplane with `clojure_nrepl_enabled=true`, confirm the log line and the port file, `M-x cider-connect-clj` from
Spacemacs, evaluate `(fp/text (repl/current-node))` on a selected node, then run a `repl/transaction!` that sets an
attribute and undo it with one Ctrl+Z; with "Permit file/read operations" off, `(slurp "/etc/hosts")` fails with a
security error, and succeeds after turning it on with no restart; with "Script execution enabled" set to No and a
restart, the log shows the not-started line and the port file is absent; repeat the connection with the middleware on
and confirm completion works in the CIDER buffer. Also see Open question 1: try the server with every Scripting
permission off, to see whether it starts at all.

## `git diff d501ffd2ff --stat`

```
 build.gradle                                       |   1 +
 docs/stages/stage-11-REPORT.md                     | 121 +++++++
 .../resources/translations/Resources_en.properties |   7 +
 freeplane_plugin_clojure/README.md                 |  43 +++
 freeplane_plugin_clojure/build.gradle              |   2 +
 .../org/freeplane/plugin/clojure/Activator.java    |  82 +++++
 .../plugin/clojure/ClojureNreplService.java        | 176 +++++++++++
 .../plugin/clojure/ClojureUserNamespace.java       |   2 +
 .../freeplane/plugin/clojure/NreplSettings.java    |  73 +++++
 .../freeplane/plugin/clojure/PermissionSource.java |   9 +
 .../src/main/resources/freeplane/repl.clj          |  89 ++++++
 .../freeplane/plugin/clojure/defaults.properties   |   3 +
 .../org/freeplane/plugin/clojure/preferences.xml   |  11 +
 .../freeplane/plugin/clojure/ActivatorTest.java    |  10 +-
 .../plugin/clojure/ClojureNreplServiceTest.java    | 352 +++++++++++++++++++++
 .../plugin/clojure/ClojureTestRunner.java          |   3 +-
 .../plugin/clojure/NreplSettingsTest.java          |  65 ++++
 .../src/test/resources/freeplane/repl_test.clj     |  43 +++
 .../freeplane/plugin/script/ScriptClassLoader.java |  10 +-
 .../plugin/script/ScriptClassLoaderTest.java       |  73 +++++
 20 files changed, 1170 insertions(+), 5 deletions(-)
```
(the report line count there is from before this paste)

## Fix commit

Commit `Stage 11 fixes: fail closed without a refresh, keep the EDT free, isolate nREPL loading`, on top of f9b5b4dd0f. Same Mac preamble, `--max-workers=2`, JDK 21.0.9, `cleanTest` first.

| | Before (f9b5b4dd0f) | After |
|---|---|---|
| Compile, Tests build | BUILD SUCCESSFUL | BUILD SUCCESSFUL |
| Clojure plugin XML total | 75, 1 skipped, 0 fail | 76, 1 skipped, 0 fail |
| Clojure runner | 35: test-main 3, fences 13, script 14, repl 5 | 37: test-main 3, fences 13, script 14, repl 4, repl.middleware 3 |
| Script plugin XML total | 104, 0 fail | 104, 0 fail |

1. **Fail closed.** `wrap-permissions` no longer skips a missing refresh. With `*refresh-permissions*` nil, an `eval` or `load-file` is not passed on: it prints a line to `*err*` and answers `{:status #{:done :error} :err "..."}` through `nrepl.transport/send` and `nrepl.misc/response-for`. Other ops pass through. The old "works without a refresh function" test is replaced by `wrap-permissions-refuses-eval-and-load-file-without-a-refresh-function` (answered with an error, handler never called) plus one for other ops.
2. **EDT.** `start()` launches the `clojure-nrepl` thread and returns at once when `SwingUtilities.isEventDispatchThread()`; elsewhere it keeps the 60 s bounded wait. The production path (Activator from `installExtension` on the EDT) is therefore asynchronous, and the log line `Clojure nREPL server on 127.0.0.1:<port>` is the signal that the server is up; `isRunning()` is false until then. New test `startOnTheEventDispatchThreadReturnsAtOnceAndTheServerComesUpLater` calls `start()` (CIDER middleware on) through `invokeAndWait`, asserts return under 2 s, then polls `isRunning()` for up to 60 s. The README Live REPL section says so.
3. **Isolated nREPL loading.** New `freeplane.repl.middleware` (`src/main/resources/freeplane/repl/middleware.clj`) holds `*refresh-permissions*`, `wrap-permissions` and the `set-descriptor!` call and is the only place requiring `nrepl.*`. `freeplane.repl` keeps the five helpers and requires nothing from nREPL (this reverses Deviation 4 of the first commit). `ClojureNreplService` requires `freeplane.repl.middleware` on the `clojure-nrepl` thread after `ClojureUserNamespace.get()` and binds the var there; a load failure is reported by the existing severe line naming the namespace. Tests are split: `freeplane.repl-test` (4) and `freeplane.repl.middleware-test` (3, added to `TEST_NAMESPACES`). The "no nREPL in `freeplane.repl`" check is the source-text one: the test reads `freeplane/repl.clj` as a resource and asserts it contains no `nrepl.`; a load-order check is unreliable because other tests in the same JVM load nREPL first. `ClojureUserNamespace` needed no change.

### Hang diagnosis

Reproduced once with `JAVA_TOOL_OPTIONS=-Djava.security.manager=allow ./gradlew ... :freeplane_plugin_clojure:test --tests '*securityManagerDenies*'`. After 75 s the `Gradle Test Executor` worker (pid 77092) was at 100 % CPU; the `Test worker` thread was RUNNABLE with 71.8 s CPU. `jstack` truncates at 1024 frames, and all 1024 are this cycle. Top 30 frames of the spinning thread:

```
"Test worker" #1 [5891] prio=5 os_prio=31 cpu=71797.37ms elapsed=74.89s tid=0x000000013b81fe00 nid=5891 runnable  [0x000000016d8ae000]
   java.lang.Thread.State: RUNNABLE
	at java.security.AccessController.getStackAccessControlContext(java.base@21.0.9/Native Method)
	at java.security.AccessController.checkPermission(java.base@21.0.9/AccessController.java:1045)
	at java.lang.SecurityManager.checkPermission(java.base@21.0.9/SecurityManager.java:411)
	at java.lang.ClassLoader.checkClassLoaderPermission(java.base@21.0.9/ClassLoader.java:2084)
	at java.lang.ClassLoader.getParent(java.base@21.0.9/ClassLoader.java:1831)
	at org.freeplane.plugin.clojure.ClojureNreplServiceTest$1.implies(ClojureNreplServiceTest.java:354)
	at org.freeplane.plugin.script.ScriptingPolicy.implies(ScriptingPolicy.java:73)
	at java.security.ProtectionDomain.implies(java.base@21.0.9/ProtectionDomain.java:330)
	at java.security.ProtectionDomain.impliesWithAltFilePerm(java.base@21.0.9/ProtectionDomain.java:362)
	at java.security.AccessControlContext.checkPermission(java.base@21.0.9/AccessControlContext.java:466)
	at java.security.AccessController.checkPermission(java.base@21.0.9/AccessController.java:1071)
	at java.lang.SecurityManager.checkPermission(java.base@21.0.9/SecurityManager.java:411)
	at java.lang.ClassLoader.checkClassLoaderPermission(java.base@21.0.9/ClassLoader.java:2084)
	at java.lang.ClassLoader.getParent(java.base@21.0.9/ClassLoader.java:1831)
	at org.freeplane.plugin.clojure.ClojureNreplServiceTest$1.implies(ClojureNreplServiceTest.java:354)
	at org.freeplane.plugin.script.ScriptingPolicy.implies(ScriptingPolicy.java:73)
	at java.security.ProtectionDomain.implies(java.base@21.0.9/ProtectionDomain.java:330)
	at java.security.ProtectionDomain.impliesWithAltFilePerm(java.base@21.0.9/ProtectionDomain.java:362)
	at java.security.AccessControlContext.checkPermission(java.base@21.0.9/AccessControlContext.java:466)
	at java.security.AccessController.checkPermission(java.base@21.0.9/AccessController.java:1071)
	at java.lang.SecurityManager.checkPermission(java.base@21.0.9/SecurityManager.java:411)
	at java.lang.ClassLoader.checkClassLoaderPermission(java.base@21.0.9/ClassLoader.java:2084)
	at java.lang.ClassLoader.getParent(java.base@21.0.9/ClassLoader.java:1831)
	at org.freeplane.plugin.clojure.ClojureNreplServiceTest$1.implies(ClojureNreplServiceTest.java:354)
	at org.freeplane.plugin.script.ScriptingPolicy.implies(ScriptingPolicy.java:73)
	at java.security.ProtectionDomain.implies(java.base@21.0.9/ProtectionDomain.java:330)
	at java.security.ProtectionDomain.impliesWithAltFilePerm(java.base@21.0.9/ProtectionDomain.java:362)
	at java.security.AccessControlContext.checkPermission(java.base@21.0.9/AccessControlContext.java:466)
	at java.security.AccessController.checkPermission(java.base@21.0.9/AccessController.java:1071)
```

Diagnosis: unbounded recursion, not a lock. The stand-in base `Policy` in the test (`ClojureNreplServiceTest$1.implies`, line 354) walks the domain's loader chain with `ClassLoader.getParent()`. With a SecurityManager installed, `getParent()` runs `checkClassLoaderPermission`, which calls `AccessController.checkPermission`, which asks the policy about the test class's own protection domain, which enters `ScriptingPolicy.implies` (line 73, delegation to the default policy) and then the stand-in policy again. The cycle is: stand-in `Policy.implies` -> `ClassLoader.getParent` -> `SecurityManager.checkPermission` -> `ProtectionDomain.implies` -> `ScriptingPolicy.implies` -> stand-in `Policy.implies`. The trigger is the stand-in policy's `getParent()` call (test scaffolding), but `ScriptingPolicy.implies` is a frame in the loop (and `ScriptingPolicy` itself calls `getParent()` in its own loop below the delegation). Per the instruction, because a production class appears in the loop, I changed nothing and the test still skips. A likely test-side fix is a per-thread reentrancy guard in the stand-in policy (return true while already inside `implies`); I did not try it.
