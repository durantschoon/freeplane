# Stage 11: Preference-gated nREPL server with optional CIDER middleware

Host: mac (minius; amended before launch on 2026-11-30. Stages 01-10 ran inside `orb-guix`, the Guix Docker
container under OrbStack, whose JDK 25 the gates preamble in `docs/stages/README.md` names. This stage ran on the
Mac instead, with `J=~/.sdkman/candidates/java/current; export JAVA_HOME=$J PATH=$J/bin:$PATH` and the same `$G`
definition, JDK 21, because test 10 needs a `SecurityManager`, which JDK 24 and later refuse and JDK 21 allows.
Corrected after launch: the first amendment said no `orb-guix` existed, having checked `orbctl list` only; the
container is a Docker container, probed with `docker container inspect -f '{{.State.Running}}' orb-guix`.)
Needs: Clojars reachable, `curl -sI https://repo.clojars.org/ | head -1` prints an HTTP status line; the JDK,
`~/.sdkman/candidates/java/current/bin/java -version 2>&1 | grep -q '"21'` succeeds. This Mac has 16 GB and other
agents on it: pass `--max-workers=2` to every Gradle invocation and run nothing else heavy in parallel.

Read `docs/stages/README.md` first (gates, guardrails, worktree setup), then `TODO_clojure.md` Part C1, then
`docs/DECISIONS.md` D-001 (the permission model this stage implements; its "How Freeplane enforces" section names
the script-plugin code to read), then
`freeplane_plugin_clojure/src/main/java/org/freeplane/plugin/clojure/ClojureUserNamespace.java` (how `user` gets the
`fp` alias), `ClojureTestRunner.java` (how `clojure.test` namespaces run, including the context class loader it sets),
and `freeplane_plugin_ai/src/main/java/org/freeplane/plugin/ai/Activator.java:113-130` (the current pattern for a
plugin that registers an `IModeControllerExtensionProvider`, loads `defaults.properties` into the
`ResourceController` and `preferences.xml` into the option panel).

## Motivation (measured)

- On 2026-11-30 the open map was driven from outside Freeplane through the 1.13 AI plugin's MCP server. Its code
  host runs Groovy only: `text/x-freeplane-script-groovy` is a constant in
  `freeplane_plugin_ai/.../tools/code/AiCodeOperationAuthorizer.java:17`, `.../tools/code/AiCodeToolSet.java:33` and
  `.../code/RoutingAiCodeHostService.java:24`. Clojure has no live channel into the running app.
- The user works in Spacemacs with CIDER and wants to evaluate against the selected node from an editor buffer; an
  agent needs the same socket programmatically. Both are nREPL clients.
- `Activator.java` is empty (stage 05 removed unused preferences), so the plugin currently registers nothing at
  runtime; this stage gives it its first real registration, following the AI plugin's shape.
- Versions on Clojars as of 2026-11-30: `nrepl/nrepl` 1.8.0, `cider/cider-nrepl` 0.64.1. Neither is on Maven
  Central (`https://repo1.maven.org/maven2/nrepl/nrepl/` answers 404), so the build needs the Clojars repository.

## The change

1. **Build.**
   - Root `build.gradle`: add `maven { url 'https://repo.clojars.org' }` to the `repositories` block that resolves
     subproject dependencies (the one with `mavenCentral()` and the knopflerfish URL, `build.gradle:42-45`). Change
     nothing else there. If dependency resolution proves that a different block is the effective one, add it there
     instead and disclose which.
   - `freeplane_plugin_clojure/build.gradle`: add `lib 'nrepl:nrepl:1.8.0'` and `lib 'cider:cider-nrepl:0.64.1'`
     next to the Clojure line. If a newer release exists on Clojars when you run, you may use it; record the exact
     versions in the report either way. `lib` is bundled into the plugin by the root build
     (`configurations.lib.files` feeds `Bundle-ClassPath` and `copyOSGiJars`), so the Deploy gate shows the jars.
2. **Settings, pure.** `NreplSettings` (package-private final class, `org.freeplane.plugin.clojure`): parses the
   three preference values into a value object and nothing else. Fields: `enabled` (boolean), `port` (int, 0 means
   ephemeral), `ciderMiddleware` (boolean). A static factory `NreplSettings.parse(String enabled, String port,
   String ciderMiddleware)` returns either a settings object or an explicit error object (one class with
   `isValid()`, `settings()`, `problem()`; no exceptions for bad input). Invalid: port not an integer, port
   outside 0..65535. Missing values are the defaults below. No I/O, no `ResourceController`, no Clojure calls.
3. **Service, imperative shell.** `ClojureNreplService` (package-private final class): constructor takes
   `NreplSettings`, the directory for the port file (`java.io.File`), the `ClassLoader` that can see the plugin's
   jars (pass `ClojureNreplService.class.getClassLoader()` from the Activator, the plugin bundle's loader), and a
   `PermissionSource` (item 3b). Methods: `start()`, `stop()`, `isRunning()`, `boundPort()`.
   - `start()` runs the server start on a dedicated non-daemon thread named `clojure-nrepl` and returns after the
     server is up or has failed, with a bounded wait (state the bound in the report). Never on the Swing EDT.
   - The `clojure-nrepl` thread's context class loader, for the whole server start including the `require`s below,
     is `ScriptClassLoader.createClassLoader(pluginLoader)` (item 3b adds that factory), created once per service
     and kept in a field. nREPL parents every session's `DynamicClassLoader` on the context class loader of the
     thread that created the session, which descends from this one, so each class the REPL compiles has the
     `ScriptClassLoader` in its chain and `ScriptingPolicy` governs it (D-001). Assumption `A-nrepl-session-loader`
     (*assumed*): nREPL 1.8 does inherit the context class loader this way; its watcher is test 3b below.
   - Bind address is always `127.0.0.1`; there is no setting for it. The class has no way to bind elsewhere.
   - Before starting the server, call `ClojureUserNamespace.get()` so the `user` namespace exists with `fp` (and the
     `repl` alias from item 5) before the first session attaches; a `ScriptException` from it is a start failure.
   - Handler: with `ciderMiddleware` false, `(nrepl.server/default-handler)`; with it true, require `cider.nrepl`
     and use `cider.nrepl/cider-nrepl-handler`. Requiring `cider.nrepl` is slow; it happens on the
     `clojure-nrepl` thread.
   - On success write the bound port, as decimal text, to `<dir>/nrepl-port`, and `LogUtils.info` one line
     `Clojure nREPL server on 127.0.0.1:<port>` (plus ` with CIDER middleware` when on). `stop()` calls
     `nrepl.server/stop-server`, deletes the port file, and is idempotent.
   - Failures (port in use, namespace fails to load, anything thrown) are logged with `LogUtils.severe` including the
     failing namespace or socket address and the class loader's `toString()`, leave `isRunning()` false, and never
     propagate out of the Activator: scripts must keep working when the REPL does not.
   - Environment assumption, named `A-nrepl-osgi-classload` (*assumed*): the plugin bundle's class loader can load
     `nrepl.*` and `cider.nrepl.*` namespaces from the bundled jars. The watcher is the severe log line above (it
     names the namespace and loader); its test asserts on that line's content, not on a proxy.
3b. **Permissioned evaluation** (D-001: a REPL form runs with exactly the permission set a Scripts-menu script
   gets at that moment).
   - `freeplane_plugin_script`: `ScriptClassLoader` gains two public methods and nothing else changes in that
     plugin. `public static ScriptClassLoader createClassLoader(ClassLoader parent)`: the existing factory with
     the parent supplied; the existing no-argument factory calls it with `GenericScript.class.getClassLoader()`.
     `public void applyPermissions(ScriptingPermissions permissions)`: calls the existing `setSecurityManager`
     with `permissions.getScriptingSecurityManager()`, so the package-private types stay package-private.
   - `PermissionSource` (package-private interface in `org.freeplane.plugin.clojure`, one method
     `ScriptingPermissions current()`). The Activator passes one that returns
     `new ScriptingPermissions(ResourceController.getResourceController().getSecuredProperties())`; tests pass
     stubs.
   - nREPL middleware `freeplane.repl/wrap-permissions`, declared with `nrepl.middleware/set-descriptor!` to run
     before `#'nrepl.middleware.interruptible-eval/interruptible-eval` and `#'nrepl.middleware.load-file/wrap-load-file`.
     For every `eval` and `load-file` message it calls the service's refresh hook (a `clojure.lang.IFn` the service
     stores in a well-known var `freeplane.repl/*refresh-permissions*` before starting the server), which does
     `scriptClassLoader.applyPermissions(permissionSource.current())`, then passes the message on unchanged. Both
     handlers from item 3 are built with this middleware added to the default stack (`nrepl.server/default-handler`
     takes extra middleware; for the CIDER handler, add it to `cider.nrepl/cider-middleware` before building).
   - "Script execution enabled" is the `maybe_boolean` property `execute_scripts_without_asking`: `true` is Yes,
     `false` is No, `ask` is Ask (`freeplane_plugin_script/.../defaults.properties`, `preferences.xml`). `start()`
     reads it once through a second `PermissionSource` method, `String scriptExecutionSetting()`. `false`: the
     server does not start and `LogUtils.info` says `Clojure nREPL server not started: script execution is
     disabled`. `true` or `ask`: start; no dialog per form (D-001 sub-decision).
   - Not enforced here, by decision: the signed-script bypass and "Permit AI requests". The README says so.
4. **Activator wiring.** `Activator.start` registers an `IModeControllerExtensionProvider` for
   `MModeController.MODENAME`, as the AI plugin does. Its `installExtension`:
   loads `defaults.properties` into `ResourceController.addDefaults`; loads `preferences.xml` into
   `modeController.getOptionPanelBuilder()`; reads the three properties, parses them with `NreplSettings.parse`,
   and if valid and enabled starts the service with `ResourceController.getFreeplaneUserDirectory()` as the port-file
   directory. An invalid setting is logged with `LogUtils.warn` naming the property and value, and the server does
   not start. `Activator.stop` stops the service. Changing a preference takes effect at the next Freeplane start;
   the tooltip says so. No property-change listener.
   - `src/main/resources/org/freeplane/plugin/clojure/defaults.properties`:
     `clojure_nrepl_enabled=false`, `clojure_nrepl_port=7888`, `clojure_nrepl_cider_middleware=false`.
   - `src/main/resources/org/freeplane/plugin/clojure/preferences.xml`: tab `plugins`, separator `clojure`, a
     `boolean`, a `number` (min 0, max 65535) and a `boolean`, in that order.
   - `freeplane/src/viewer/resources/translations/Resources_en.properties`: keys `OptionPanel.separator.clojure=Clojure`,
     `OptionPanel.clojure_nrepl_enabled`, `.tooltip`, `OptionPanel.clojure_nrepl_port`, `.tooltip`,
     `OptionPanel.clojure_nrepl_cider_middleware`, `.tooltip`. The enabled tooltip states: development feature;
     listens on localhost only; every evaluation runs under the Scripting preferences' permission set, exactly as a
     script from the Scripts menu does, and turning this on is the consent that the Scripts menu asks for per
     script; takes effect after restart. English only; add the keys next to the existing `OptionPanel.clojure`
     or `OptionPanel.separator.*` entries, keeping the file's ordering convention.
5. **`freeplane.repl` namespace**, `src/main/resources/freeplane/repl.clj`, accrete-only like `freeplane.script`,
   docstrings on every public function:
   - `(controller)` returns `(org.freeplane.plugin.script.proxy.ScriptUtils/c)`.
   - `(current-node)` returns `(ScriptUtils/node)`.
   - `(selected-nodes)` returns `(vec (.getSelecteds (controller)))`.
   - `(on-edt f)` calls `f` with no arguments on the Swing event dispatch thread: directly when already on it,
     otherwise through `SwingUtilities/invokeAndWait`; returns `f`'s value; an exception thrown by `f` is rethrown
     as the original exception (unwrap `InvocationTargetException`), never as a wrapper.
   - `(transaction! f)` runs `f` through `on-edt` inside one undo step: `startTransaction` on
     `(Controller/getCurrentModeController)` cast to `MModeController` (the pattern in
     `freeplane_plugin_script/.../ExecuteScriptAction.java:101-102`), `commit` on success, `rollback` then rethrow on
     any `Throwable`; returns `f`'s value.
   - `wrap-permissions` and `*refresh-permissions*` from item 3b live here too, after the functions above.
   - `ClojureUserNamespace.createUserNamespace` additionally requires `freeplane.repl` and aliases it as `repl`,
     in the same guarded block as `fp`. A failure to load `freeplane.repl` is reported the way an `fp` failure is.
6. **Tests.**
   - `NreplSettingsTest` (JUnit): defaults when all three strings are null; valid parse; non-integer port;
     port `-1`; port `65536`; port `0` accepted. Each invalid case yields `isValid()` false and a `problem()` that
     names the property.
   - `ClojureNreplServiceTest` (JUnit, no Freeplane app): uses a `TemporaryFolder` as the port-file directory and
     `ClojureNreplServiceTest.class.getClassLoader()`. Cases:
     1. start with port 0: `isRunning()` true, `boundPort()` > 0, `nrepl-port` file holds that number;
     2. a client evaluates: connect with `nrepl.core/connect`, `nrepl.core/client` with a 10 s timeout,
        `nrepl.core/message` `{:op "eval" :code "(+ 1 2)"}`, and `nrepl.core/response-values` yields `[3]`;
     3. the `user` namespace in a session has `fp` and `repl`: evaluating `(str fp/text)` and `(str repl/on-edt)`
        returns strings naming `freeplane.script` and `freeplane.repl`;
     4. `describe` op with middleware off: `:ops` lacks `complete`; a second service instance with middleware on:
        `:ops` contains `complete` (this proves `cider.nrepl` loads from the bundled jar);
     5. `stop()`: connecting to the old port fails and the port file is gone; a second `stop()` is harmless;
     6. port in use: start a `java.net.ServerSocket` on a free port first, then a service on that port:
        `isRunning()` false, and the severe log line names `127.0.0.1:<port>` (capture through `LogUtils` the way an
        existing test does, or by temporarily adding a `java.util.logging.Handler` to the logger `LogUtils` writes to;
        say which);
     7. (3b, watcher for `A-nrepl-session-loader`) a session evaluating
        `(loop [l (.getContextClassLoader (Thread/currentThread))] (cond (nil? l) nil (instance? org.freeplane.plugin.script.ScriptClassLoader l) true :else (recur (.getParent l))))`
        returns `true`;
     8. (3b) with a stub `PermissionSource` whose flags all start false, evaluate one form, then
        `scriptClassLoader.implies(new FilePermission("/x", "read"))` is false; flip the stub's read flag, evaluate
        another form, and it is true: the refresh happens per evaluation, through the middleware, not at start;
     9. (3b) with a stub reporting `scriptExecutionSetting()` of `"false"`, `start()` leaves `isRunning()` false and
        logs the not-started line; `"ask"` starts;
     10. (3b, enforcement) with a `SecurityManager` installed for the test and `ScriptingPolicy` in place the way
        `freeplane_plugin_script`'s own tests arrange it (if none does, say so and use
        `ScriptingPolicy.installRestrictingPolicy()` plus `System.setSecurityManager(new SecurityManager())`),
        `(slurp "<temp file>")` with read denied fails with `java.security.AccessControlException` in the eval
        error, and succeeds with read allowed. `Assume` the manager can be installed; on a JDK that refuses
        (24+), the test skips and the report says so under Gate results.
   - `ScriptClassLoaderTest` (JUnit, `freeplane_plugin_script`): `createClassLoader(parent)` has that parent;
     `applyPermissions` with all four flags off makes `implies(FilePermission("/x","read"))` false, with read on
     true, with all four on `implies(AllPermission)` true.
   - `src/test/resources/freeplane/repl_test.clj` (`freeplane.repl-test`, added to `TEST_NAMESPACES` in
     `ClojureTestRunner.java`): `on-edt` runs its function on the EDT (`SwingUtilities/isEventDispatchThread`
     observed inside `f` is true from a non-EDT caller and the value comes back); an exception thrown inside `f`
     arrives unwrapped as its own class; `transaction!` and the controller functions are not unit-tested here
     because they need the application; say so in a comment. Run the suite with `-Djava.awt.headless=true` if the
     EDT refuses to start otherwise, and record which.
7. **README.** `freeplane_plugin_clojure/README.md` gains a "Live REPL" section under 60 lines: the three
   preferences, the port file, connecting from CIDER (`M-x cider-connect-clj`, host `localhost`, the port from the
   file) and from a terminal (`clj -M -m nrepl.cmdline --connect --port <port>`), what `repl/on-edt` and
   `repl/transaction!` are for, and the security note: evaluations run under the Scripting preferences, changes
   there apply at the next form, "Script execution enabled: No" keeps the server down, and neither the signed-script
   bypass nor "Permit AI requests" applies to the REPL (D-001).

## Allowed files

- `build.gradle` (root; only the Clojars repository line)
- `freeplane_plugin_clojure/build.gradle` (only the two `lib` lines)
- `freeplane_plugin_clojure/src/main/java/org/freeplane/plugin/clojure/{Activator,NreplSettings,ClojureNreplService,PermissionSource}.java`
  (`Activator` edited; the other three new)
- `freeplane_plugin_script/src/main/java/org/freeplane/plugin/script/ScriptClassLoader.java` (only the two public
  methods from item 3b) and `freeplane_plugin_script/src/test/java/org/freeplane/plugin/script/ScriptClassLoaderTest.java` (new)
- `freeplane_plugin_clojure/src/main/java/org/freeplane/plugin/clojure/ClojureUserNamespace.java` (only the
  `freeplane.repl` require and `repl` alias)
- `freeplane_plugin_clojure/src/main/resources/org/freeplane/plugin/clojure/{defaults.properties,preferences.xml}` (new)
- `freeplane_plugin_clojure/src/main/resources/freeplane/repl.clj` (new)
- `freeplane/src/viewer/resources/translations/Resources_en.properties` (only the seven keys)
- `freeplane_plugin_clojure/src/test/java/org/freeplane/plugin/clojure/{NreplSettingsTest,ClojureNreplServiceTest}.java` (new)
- `freeplane_plugin_clojure/src/test/java/org/freeplane/plugin/clojure/ClojureTestRunner.java` (only the namespace list)
- `freeplane_plugin_clojure/src/test/resources/freeplane/repl_test.clj` (new)
- `freeplane_plugin_clojure/README.md` (the new section only)
- `docs/stages/stage-11-REPORT.md` (new)

`script.clj`, `fences.clj`, the engine classes, `GenericScript`, `ScriptingPermissions`, `ScriptingSecurityManager`
and `TODO_clojure.md` are not yours.

## Unspecified behaviour you must decide and disclose

- A second `start()` on a running service: no-op returning normally, or `IllegalStateException`. Pick one and test it.
- The bounded wait in `start()` and what `isRunning()` reports if the server is still coming up when it expires.
- Whether the port file is written before or after the log line, and what happens if the directory is not writable
  (the server must still run; say how the user learns the port).
- How you capture the severe log line in test 6.

## Definition of Done

- Compile, Tests and Deploy gates pass. Report the Clojure plugin XML total **and** the runner's per-namespace line,
  with the script plugin still at 99/99. Baseline both before your change in the same worktree (`cleanTest` first).
- Deploy gate: `BIN/plugins/org.freeplane.plugin.clojure/lib/` lists the nrepl and cider-nrepl jars (and whatever
  they pull in); paste the listing.
- `git grep -n 'ScriptingPermissions' -- freeplane_plugin_clojure` hits only `PermissionSource.java`,
  `ClojureNreplService.java`, `Activator.java` and their tests: the REPL reaches the permissions through
  `ScriptClassLoader.applyPermissions` and nowhere else.
- Java 8 API gate is clean for the Java you wrote. Also record the highest class-file major version inside the two
  new jars (`unzip -p <jar> <some .class> | od -An -tx1 -N8`, or Python `zipfile`): if it is above 52, say so under
  Deviations; do not try to fix it.
- `git diff --stat -- freeplane_plugin_script` lists only `ScriptClassLoader.java` and `ScriptClassLoaderTest.java`;
  `GenericScript`, `ScriptingPermissions`, `ScriptingSecurityManager` and the script engine are untouched.

## Commit

One commit on branch `stage-11`, message exactly:

`Add a preference-gated nREPL server with optional CIDER middleware to the Clojure plugin`

The body ends with `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. Do not push.

## Report (`docs/stages/stage-11-REPORT.md`, same commit)

Sections: Summary; Files changed; Gate results (baseline and final, exact commands, JDK version, dependency
versions resolved); Decisions on unspecified behaviour; Deviations; Open questions; **Manual acceptance (for the
coordinator and user, not run by you)**: start Freeplane with `clojure_nrepl_enabled=true`, confirm the log line and
the port file, `M-x cider-connect-clj` from Spacemacs, evaluate `(fp/text (repl/current-node))` on a selected node,
then run a `repl/transaction!` that sets an attribute and undo it with one Ctrl+Z; with "Permit file/read
operations" off, `(slurp "/etc/hosts")` fails with a security error, and succeeds after turning it on with no
restart; with "Script execution enabled" set to No and a restart, the log shows the not-started line and the port
file is absent; repeat the connection with the middleware on and confirm completion works in the CIDER buffer.

## Blocked protocol

Stop, commit nothing, and write the report with a `BLOCKED` section (exact output, the decision you need) if:
`nrepl` or `cider-nrepl` cannot be resolved from Clojars through the existing Gradle setup; `cider.nrepl` cannot be
required inside the test JVM (classpath or Clojure-version conflict with 1.12.2); the OSGi bundle fails to resolve
after adding the jars (Deploy gate); `invokeAndWait` cannot run in the test JVM even headless; or test 7 shows nREPL sessions do not inherit the
context class loader (`A-nrepl-session-loader` false), since the permission design then needs a decision, not a
workaround. Do not vendor
jars, pin a different Clojure, or weaken a test to pass. Return that text as your final message.
