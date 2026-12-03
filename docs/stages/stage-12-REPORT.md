# Stage 12 report: BLOCKED at the Deploy gate (`build -x test` fails twice in `:freeplane:check_translation`)

Branch `stage-12`, base `6d1a36f8c0`. Executor ran on this Mac (minius), JDK 21.0.9 (`~/.sdkman/candidates/java/current`,
Oracle GraalVM 21.0.9+7.1), Python 3.12.0.

## BLOCKED

Blocking condition hit (prompt, Blocked protocol): "`build -x test` fails twice in a module outside your allow-list".

Both runs of `${=G} build -x test` (the second after `${=G} --stop`, which stopped 1 daemon) failed in module `:freeplane`,
task `check_translation`, identical output:

```
> Task :freeplane:check_translation FAILED
[ant:check_translation] /Users/durant/Repos/others/freeplane/.claude/worktrees/stage-12/freeplane/src/viewer/resources/translations/Resources_en.properties requires formatting - content changed

* Where:
Script '/Users/durant/Repos/others/freeplane/.claude/worktrees/stage-12/freeplane/format_translation.gradle' line: 46

* What went wrong:
Execution failed for task ':freeplane:check_translation'.
> 1 files require proper formatting - run format_translation to fix

BUILD FAILED in 5s      (first run, wall 6 s)
BUILD FAILED in 9s      (second run, after --stop, wall 11 s)
```

Cause (read, not changed): the file is untouched by this stage (`git diff 6d1a36f8c0 -- freeplane/` is empty), so the base
commit already fails this gate. Its last change is stage 11's commit `49efe86578`, which inserted six
`OptionPanel.clojure_nrepl_*` keys after `OptionPanel.cloudshape` (lines 1455-1460) and `OptionPanel.separator.clojure`
after `OptionPanel.separator.clones` (line 1878). `FormatTranslationCheck` wants the keys sorted; `clo**j**ure` sorts before
`clo**n**es` and `clo**u**d`, so both insertions are out of order. Stage 11's Deploy gate was `copyOSGiJars` only, which
does not run `check`, so this was never seen. No `BIN/` was produced, so the in-app acceptance could not run.

Why each permitted path is closed:
- Fixing the file (`./gradlew :freeplane:format_translation`, or moving the seven lines) edits
  `freeplane/src/viewer/resources/translations/Resources_en.properties`, which is not on the allow-list.
- Running `build -x test -x check_translation` (or `--continue`) would replace the gate command the prompt specifies.
- The prompt makes the second failure Blocked explicitly.

Decision needed from the coordinator: fix the sort order on `clojure-plugin` (e.g. run `format_translation` there and
check the diff touches only those seven lines), or authorise `-x :freeplane:check_translation` for the Deploy gate; then
re-launch or resume this stage.

### State of the work at the block (not committed, per the Blocked protocol)

The implementation (sections 1-3 of the prompt) was done and passes the Compile and Tests gates; sections 4 (acceptance
script + README) and 5 (plugin README) were not started, because the Deploy gate comes before the acceptance and the
protocol says stop. The uncommitted changes are left in the worktree
(`/Users/durant/Repos/others/freeplane/.claude/worktrees/stage-12`, `git diff` there) and the full diff is in the appendix
below so nothing is lost if the worktree goes.

| | Baseline (`6d1a36f8c0`, unmodified) | With the uncommitted changes |
|---|---|---|
| Compile | BUILD SUCCESSFUL | BUILD SUCCESSFUL |
| Tests build | BUILD SUCCESSFUL (24 s) | BUILD SUCCESSFUL (10 s) |
| Clojure plugin, XML total (after cleanTest) | 76 tests, 1 skipped, 0 fail, 0 error | 80 tests, 1 skipped, 0 fail, 0 error |
| Clojure runner line | `test-main: 3; fences-test: 13; script-test: 14; freeplane.repl-test: 4; freeplane.repl.middleware-test: 3` (37) | `test-main: 3; fences-test: 13; script-test: 14; freeplane.repl-test: 4; freeplane.repl.middleware-test: 7` (41), 0 failures, 0 errors |
| Script plugin, XML total | 104, 0 fail | 104, 0 fail |
| Skipped | `securityManagerDeniesFileReadUnlessThePreferencePermitsIt` | same (still skips) |
| Deploy (`build -x test`) | not run on base before editing; fails on base by construction (file untouched) | FAILED twice, see above |

Command (baseline and final): `${=G} :freeplane_plugin_clojure:cleanTest :freeplane_plugin_script:cleanTest
:freeplane_plugin_clojure:compileJava :freeplane_plugin_clojure:compileTestJava :freeplane_plugin_clojure:test
:freeplane_plugin_script:test`, with the Mac preamble from the prompt. Counts summed from `build/test-results/test/*.xml`.

Java 8 API gate: grep of added Java lines for `readString|List.of|Set.of|Map.of|var |isBlank|.strip(|.repeat(|writeString`:
no hits. `git grep -n getPermissiveScriptingPermissions -- freeplane_plugin_clojure`: `ClojureNreplService.java:87` once,
plus the pre-existing `ClojureGenericScriptTest.java` (3, stage-earlier tests). `build.gradle` unchanged.

Evidence the forcing matters (mutation run, reverted): with `.setContextClassLoader thread loader` in the middleware
replaced by `(identity loader)`, T3 and T4 fail (`expected: "472942275" but was: "1114305917"`; the "was" hash is the
first service's server loader, i.e. sessions silently permissive), all other service tests pass. Restored afterwards.

### Findings so far that the coordinator should know before resuming

1. **T2 as written only holds in a fresh JVM.** Clojure loads `nrepl.server` once per JVM, so in the Gradle test JVM
   its classes descend from the server loader of the *first* service any test started (`permissionsAreRefreshed...`
   runs first), not T2's. Literal T2 failed in the suite (`expected: "945917681" but was: "144992379"`) and passed alone
   (`--tests '*ClojureNreplServiceTest.nreplsOwnClasses*'`, BUILD SUCCESSFUL). nREPL/Clojure's load-once semantics explain
   it, so I did not treat it as the Blocked design finding. The uncommitted T2 records every service's server loader (a
   new `@After`), asserts the probe matches one of them, that it `implies(AllPermission)`, that it is not this service's
   session loader, and, when no earlier service exists in the JVM, that it is this service's `serverClassLoader()`.
   Coordinator: accept or specify otherwise.
2. **The existing `wrap-permissions-refreshes-only-for-eval-and-load-file` test contradicts the new refusal rule**: it
   sends `eval` with only `*refresh-permissions*` bound; with `*session-class-loader*` nil the prompt requires a refusal
   (and the message has no transport). It would pass in the Gradle JVM only because an earlier service `bindRoot`s the
   var. Uncommitted resolution: a `use-fixtures :each` in `middleware_test.clj` (an addition) binds an empty
   `URLClassLoader` as `*session-class-loader*` for every test in the namespace; T5's nil cases bind nil explicitly.
3. **T4 needs a running evaluation.** `interrupt` on an idle session answers `session-idle` and does not respawn the
   thread (`session-exec` `:interrupt` returns `:idle` before `reset-state`). The uncommitted T4 sends
   `(Thread/sleep 60000)` with id `long-running`, retries `interrupt` (every 50 ms, up to 100 times) until it is not
   `session-idle`, asserts no `error` status, then probes.
4. **CIDER's deferred namespaces will compile under the session loader.** Forcing the session loader for *every*
   message means CIDER ops that lazily `require` their implementation namespaces on first use (on a handler thread,
   `Compiler/LOADER` unbound, so the context loader is used) compile those namespaces under the restricted loader. With
   every Scripting switch off, CIDER features that read files or the classpath may then be denied. Not measured (no
   BIN); the acceptance's `restricted` scenario has CIDER off and `file-read` has file read on, so it would not show it.
5. **Ephemeral (session-less) evals run on `nrepl.middleware.session/ephemeral-executor`**, a JVM-wide pool whose
   thread factory captures `(dynamic-classloader)` when the delay is first forced. In the app that happens inside the
   middleware, so it is `DynamicClassLoader(session loader)`; after a stop/start in the same JVM it stays the *old*
   session loader, which no longer gets refreshed. The same holds for `*refresh-permissions*`/`*session-class-loader*`
   being single JVM-wide roots (stage 11 Deviation 6).

## Decisions on unspecified behaviour (as implemented, uncommitted)

1. `close`, `ls-sessions` (and `interrupt`, `describe`, everything except clone/eval/load-file) pass through unchanged
   while `*session-class-loader*` is nil. `interrupt` cannot respawn a thread then, since eval is refused and nothing runs.
2. A null previous context class loader is restored as null (`setContextClassLoader(null)`); tested.
3. For eval/load-file the `*refresh-permissions*` check comes first, with the stage 11 refusal text unchanged; then the
   `*session-class-loader*` check, whose `:err` is `freeplane.repl.middleware/*session-class-loader* is not set: REPL
   sessions cannot be confined to the restricted class loader, so this <op> was refused.` Both print one line to `*err*`.
4. The refresh runs inside the context-loader switch, immediately before the handler.
5. Acceptance-related decisions (log patterns, denial field, port-file polling): not reached.

## Deviations

1. Stopped at the Deploy gate per the Blocked protocol; only this report is committed. Implementation left uncommitted in
   the worktree and reproduced in the appendix.
2. T2 differs from the prompt's literal assertion (finding 1).
3. Added `use-fixtures` to `middleware_test.clj`, which changes the environment of the three existing tests there (finding 2).
4. T4 starts a long evaluation before the interrupt (finding 3).
5. T5 is four `deftest`s, not one: describe+clone observe the loader; restore after throw; restore of a null previous
   loader (decision 2); nil loader refuses clone, eval, load-file and passes describe.
6. `ClojureNreplService.startServer` also applies `permissionSource.current()` to the session loader at start, as the
   prompt says; the refresh function and `*session-class-loader*` both get the session loader.
7. `${=G} --stop` was run before the second `build -x test` (as the prompt says); it stopped one daemon, which may have
   belonged to another agent on this Mac.
8. A mutation run (forcing disabled) and an isolated T2 run were extra Gradle invocations beyond the gates.

## Open questions

1. Findings 4 and 5 above (CIDER lazy loads under the restricted loader; ephemeral executor pinned to the first session
   loader).
2. The ephemeral-session behaviour also affects the existing `replSessionsInheritTheScriptClassLoader` test, which
   evaluates without a session: it only asserts *some* `ScriptClassLoader` is above the context loader, which holds for a
   stale one too.
3. Whether other modules also fail `check` after `check_translation` is fixed is unknown: the build stopped at the first
   failure (no `--continue`).

## Manual acceptance (for the coordinator and user, not run by you)

Stage 11's list, unchanged: start Freeplane with `clojure_nrepl_enabled=true`, confirm the log line and the port file,
`M-x cider-connect-clj` from Spacemacs, evaluate `(fp/text (repl/current-node))` on a selected node, then run a
`repl/transaction!` that sets an attribute and undo it with one Ctrl+Z; with "Permit file/read operations" off,
`(slurp "/etc/hosts")` fails with a security error, and succeeds after turning it on with no restart; with "Script
execution enabled" set to No and a restart, the log shows the not-started line and the port file is absent; repeat the
connection with the middleware on and confirm completion works in the CIDER buffer. Plus: with all four Scripting
switches off, `cider-connect-clj` connects and `(+ 1 2)` evaluates; with them off, `(slurp "/etc/hosts")` is denied;
after switching file read on, it succeeds without a restart. (Only meaningful once the uncommitted change is committed.)

## `git diff 6d1a36f8c0 --stat` (committed: this report only)

```
 docs/stages/stage-12-REPORT.md | 581 +++ (1 file changed, 581 insertions)
```

Uncommitted in the worktree:

```
 .../plugin/clojure/ClojureNreplService.java        |  20 +++-
 .../main/resources/freeplane/repl/middleware.clj   |  88 +++++++++++---
 .../plugin/clojure/ClojureNreplServiceTest.java    | 132 +++++++++++++++++++++
 .../resources/freeplane/repl/middleware_test.clj   |  84 +++++++++++++
 4 files changed, 302 insertions(+), 22 deletions(-)
```

## Appendix: uncommitted diff

```diff
diff --git a/freeplane_plugin_clojure/src/main/java/org/freeplane/plugin/clojure/ClojureNreplService.java b/freeplane_plugin_clojure/src/main/java/org/freeplane/plugin/clojure/ClojureNreplService.java
index 313cf3f45b..35cd41155b 100644
--- a/freeplane_plugin_clojure/src/main/java/org/freeplane/plugin/clojure/ClojureNreplService.java
+++ b/freeplane_plugin_clojure/src/main/java/org/freeplane/plugin/clojure/ClojureNreplService.java
@@ -11,6 +11,7 @@ import javax.swing.SwingUtilities;
 
 import org.freeplane.core.util.LogUtils;
 import org.freeplane.plugin.script.ScriptClassLoader;
+import org.freeplane.plugin.script.ScriptingPermissions;
 
 import clojure.java.api.Clojure;
 import clojure.lang.AFn;
@@ -31,6 +32,7 @@ final class ClojureNreplService {
     private final PermissionSource permissionSource;
     private final Object lifecycleLock = new Object();
     private volatile ScriptClassLoader scriptClassLoader;
+    private volatile ScriptClassLoader serverClassLoader;
     private volatile Object server;
     private volatile int boundPort = -1;
 
@@ -81,15 +83,21 @@ final class ClojureNreplService {
     private void startServer() {
         String step = "creating the script class loader";
         try {
-            ScriptClassLoader loader = ScriptClassLoader.createClassLoader(pluginLoader);
-            scriptClassLoader = loader;
-            Thread.currentThread().setContextClassLoader(loader);
+            ScriptClassLoader serverLoader = ScriptClassLoader.createClassLoader(pluginLoader);
+            serverLoader.applyPermissions(ScriptingPermissions.getPermissiveScriptingPermissions());
+            serverClassLoader = serverLoader;
+            ScriptClassLoader sessionLoader = ScriptClassLoader.createClassLoader(pluginLoader);
+            sessionLoader.applyPermissions(permissionSource.current());
+            scriptClassLoader = sessionLoader;
+            Thread.currentThread().setContextClassLoader(serverLoader);
             step = "namespace freeplane.repl";
             ClojureUserNamespace.get();
             IFn require = Clojure.var("clojure.core", "require");
             step = "namespace freeplane.repl.middleware";
             require.invoke(Symbol.intern("freeplane.repl.middleware"));
-            ((Var) Clojure.var("freeplane.repl.middleware", "*refresh-permissions*")).bindRoot(refreshPermissions(loader));
+            ((Var) Clojure.var("freeplane.repl.middleware", "*refresh-permissions*"))
+                    .bindRoot(refreshPermissions(sessionLoader));
+            ((Var) Clojure.var("freeplane.repl.middleware", "*session-class-loader*")).bindRoot(sessionLoader);
             step = "namespace nrepl.server";
             require.invoke(Symbol.intern("nrepl.server"));
             Object handler = settings.ciderMiddleware() ? ciderHandler(require) : defaultHandler();
@@ -179,4 +187,8 @@ final class ClojureNreplService {
     ScriptClassLoader scriptClassLoader() {
         return scriptClassLoader;
     }
+
+    ScriptClassLoader serverClassLoader() {
+        return serverClassLoader;
+    }
 }
diff --git a/freeplane_plugin_clojure/src/main/resources/freeplane/repl/middleware.clj b/freeplane_plugin_clojure/src/main/resources/freeplane/repl/middleware.clj
index 269a4216ef..a59292531a 100644
--- a/freeplane_plugin_clojure/src/main/resources/freeplane/repl/middleware.clj
+++ b/freeplane_plugin_clojure/src/main/resources/freeplane/repl/middleware.clj
@@ -1,9 +1,12 @@
 (ns freeplane.repl.middleware
-  "nREPL middleware that applies the Scripting preferences' permission set
-  before every evaluation. Loaded only when the nREPL server starts."
+  "nREPL middleware that makes the restricted session class loader the context
+  class loader for every message and applies the Scripting preferences'
+  permission set to it before every evaluation. Loaded only when the nREPL
+  server starts."
   (:require [nrepl.middleware :as middleware]
             [nrepl.middleware.interruptible-eval]
             [nrepl.middleware.load-file]
+            [nrepl.middleware.session]
             [nrepl.misc :as misc]
             [nrepl.transport :as transport]))
 
@@ -13,28 +16,77 @@
   nREPL service stores it here before the server starts."
   nil)
 
+(def ^:dynamic *session-class-loader*
+  "The restricted class loader REPL sessions are created under. The Clojure
+  plugin's nREPL service stores it here before the server starts; every message
+  is handled with it as the thread's context class loader, so a session's
+  DynamicClassLoader (made by clone, or by interrupt when it replaces the
+  session thread) is parented on it."
+  nil)
+
+(def ^:private evaluation-ops #{"eval" "load-file"})
+
+(def ^:private session-loader-ops #{"clone" "eval" "load-file"})
+
+(defn- refuse
+  "Answers message with an error and does not pass it on. var-name names the
+  unset var; err is the text the client receives."
+  [message op var-name err]
+  (binding [*out* *err*]
+    (println (str "freeplane.repl.middleware: " var-name " is not set; refusing") op))
+  (transport/send (:transport message)
+                  (misc/response-for message {:status #{:done :error} :err err})))
+
+(defn- call-with-context-class-loader
+  "Calls f with loader as the current thread's context class loader and puts
+  the previous context class loader (null included) back afterwards, also when
+  f throws."
+  [^ClassLoader loader f]
+  (let [thread (Thread/currentThread)
+        previous (.getContextClassLoader thread)]
+    (try
+      (.setContextClassLoader thread loader)
+      (f)
+      (finally
+        (.setContextClassLoader thread previous)))))
+
 (defn wrap-permissions
-  "nREPL middleware: before every eval and load-file message, refreshes the
-  permission set from the Scripting preferences, then passes the message on
-  unchanged. When no refresh function is set, answers eval and load-file with
-  an error and does not call the handler."
+  "nREPL middleware. Handles every message with *session-class-loader* as the
+  thread's context class loader, and before every eval and load-file message
+  refreshes the permission set from the Scripting preferences. Without a
+  refresh function, eval and load-file are answered with an error; without a
+  session class loader, clone, eval and load-file are. Refused messages are not
+  passed on; other ops pass through unchanged when no session class loader is
+  set."
   [handler]
   (fn [{:keys [op] :as message}]
-    (if (contains? #{"eval" "load-file"} op)
-      (if-let [refresh *refresh-permissions*]
-        (do (refresh)
-            (handler message))
-        (do (binding [*out* *err*]
-              (println "freeplane.repl.middleware: *refresh-permissions* is not set; refusing" op))
-            (transport/send (:transport message)
-                            (misc/response-for message
-                                               {:status #{:done :error}
-                                                :err "freeplane.repl.middleware/*refresh-permissions* is not set: the Scripting permissions cannot be applied, so this evaluation was refused.\n"}))))
-      (handler message))))
+    (let [refresh *refresh-permissions*
+          session-loader *session-class-loader*]
+      (cond
+        (and (evaluation-ops op) (nil? refresh))
+        (refuse message op "*refresh-permissions*"
+                "freeplane.repl.middleware/*refresh-permissions* is not set: the Scripting permissions cannot be applied, so this evaluation was refused.\n")
+
+        (and (session-loader-ops op) (nil? session-loader))
+        (refuse message op "*session-class-loader*"
+                (str "freeplane.repl.middleware/*session-class-loader* is not set: REPL sessions cannot be confined to the restricted class loader, so this "
+                     op " was refused.\n"))
+
+        (nil? session-loader)
+        (handler message)
+
+        :else
+        (call-with-context-class-loader
+         session-loader
+         (fn []
+           (when (evaluation-ops op)
+             (refresh))
+           (handler message)))))))
 
 (middleware/set-descriptor!
  #'wrap-permissions
  {:requires #{}
   :expects #{#'nrepl.middleware.interruptible-eval/interruptible-eval
-             #'nrepl.middleware.load-file/wrap-load-file}
+             #'nrepl.middleware.load-file/wrap-load-file
+             #'nrepl.middleware.session/session}
   :handles {}})
diff --git a/freeplane_plugin_clojure/src/test/java/org/freeplane/plugin/clojure/ClojureNreplServiceTest.java b/freeplane_plugin_clojure/src/test/java/org/freeplane/plugin/clojure/ClojureNreplServiceTest.java
index 22cdd3c314..29033a8355 100644
--- a/freeplane_plugin_clojure/src/test/java/org/freeplane/plugin/clojure/ClojureNreplServiceTest.java
+++ b/freeplane_plugin_clojure/src/test/java/org/freeplane/plugin/clojure/ClojureNreplServiceTest.java
@@ -13,6 +13,7 @@ import java.net.ServerSocket;
 import java.net.Socket;
 import java.nio.charset.StandardCharsets;
 import java.nio.file.Files;
+import java.security.AllPermission;
 import java.security.Permission;
 import java.security.Policy;
 import java.security.ProtectionDomain;
@@ -344,6 +345,137 @@ public class ClojureNreplServiceTest {
         }
     }
 
+    private static final class Connection implements Closeable {
+        final Closeable transport;
+        final Object client;
+
+        Connection(int port) {
+            Clojure.var("clojure.core", "require").invoke(Symbol.intern("nrepl.core"));
+            transport = (Closeable) Clojure.var("nrepl.core", "connect").invoke(Keyword.intern("port"), port);
+            client = Clojure.var("nrepl.core", "client").invoke(transport, 10000);
+        }
+
+        String newSession() {
+            return (String) Clojure.var("nrepl.core", "new-session").invoke(client);
+        }
+
+        Object message(Object... keysAndValues) {
+            Object responses = Clojure.var("nrepl.core", "message").invoke(client, RT.mapUniqueKeys(keysAndValues));
+            return Clojure.var("nrepl.core", "combine-responses").invoke(responses);
+        }
+
+        Object sendOnly(Object... keysAndValues) {
+            return Clojure.var("nrepl.core", "message").invoke(client, RT.mapUniqueKeys(keysAndValues));
+        }
+
+        String sessionValue(String session, String code) {
+            Object combined = message(Keyword.intern("op"), "eval", Keyword.intern("code"), code,
+                Keyword.intern("session"), session);
+            Object values = field(combined, "value");
+            assertThat(values).as("eval of %s answered %s", code, combined).isNotNull();
+            return String.valueOf(Clojure.var("clojure.core", "first").invoke(values));
+        }
+
+        @Override
+        public void close() throws java.io.IOException {
+            transport.close();
+        }
+    }
+
+    private static String firstScriptClassLoaderAbove(String form) {
+        return "(loop [l (.getClassLoader (class " + form + "))] "
+            + "(cond (nil? l) nil "
+            + "(instance? org.freeplane.plugin.script.ScriptClassLoader l) (System/identityHashCode l) "
+            + ":else (recur (.getParent l))))";
+    }
+
+    @Test
+    public void theServerLoaderIsPermissiveAndTheSessionLoaderIsNot() {
+        permissions.flags.put(ScriptingPermissions.RESOURCES_EXECUTE_SCRIPTS_WITHOUT_READ_RESTRICTION, false);
+        ClojureNreplService service = startedService();
+
+        assertThat(service.serverClassLoader().implies(new FilePermission("/x", "read"))).isTrue();
+        assertThat(service.scriptClassLoader().implies(new FilePermission("/x", "read"))).isFalse();
+    }
+
+    // Clojure loads a namespace once per JVM, so nREPL's classes descend from the server loader of the first
+    // service started in this test JVM; every service's server loader is recorded to find that one.
+    private static final List<ScriptClassLoader> SERVER_LOADERS_OF_EARLIER_SERVICES = new ArrayList<ScriptClassLoader>();
+
+    @After
+    public void recordServerLoaders() {
+        for (ClojureNreplService service : startedServices) {
+            if (service.serverClassLoader() != null) {
+                SERVER_LOADERS_OF_EARLIER_SERVICES.add(service.serverClassLoader());
+            }
+        }
+    }
+
+    @Test
+    public void nreplsOwnClassesDescendFromTheServerLoader() throws Exception {
+        ClojureNreplService service = startedService();
+        List<ScriptClassLoader> serverLoaders = new ArrayList<ScriptClassLoader>(SERVER_LOADERS_OF_EARLIER_SERVICES);
+        serverLoaders.add(service.serverClassLoader());
+
+        try (Connection connection = new Connection(service.boundPort())) {
+            String session = connection.newSession();
+            String probe = connection.sessionValue(session, firstScriptClassLoaderAbove("nrepl.server/start-server"));
+
+            ScriptClassLoader loadedNrepl = null;
+            for (ScriptClassLoader serverLoader : serverLoaders) {
+                if (probe.equals(Integer.toString(System.identityHashCode(serverLoader)))) {
+                    loadedNrepl = serverLoader;
+                }
+            }
+            assertThat(loadedNrepl).as("server loader with identity hash %s", probe).isNotNull();
+            assertThat(loadedNrepl.implies(new AllPermission())).isTrue();
+            assertThat(probe).isNotEqualTo(Integer.toString(System.identityHashCode(service.scriptClassLoader())));
+            if (SERVER_LOADERS_OF_EARLIER_SERVICES.isEmpty()) {
+                assertThat(loadedNrepl).isSameAs(service.serverClassLoader());
+            }
+        }
+    }
+
+    @Test
+    public void sessionCompiledClassesDescendFromTheSessionLoader() throws Exception {
+        ClojureNreplService service = startedService();
+
+        try (Connection connection = new Connection(service.boundPort())) {
+            String session = connection.newSession();
+            String probe = connection.sessionValue(session, firstScriptClassLoaderAbove("(fn [])"));
+
+            assertThat(probe).isEqualTo(Integer.toString(System.identityHashCode(service.scriptClassLoader())));
+            assertThat(probe).isNotEqualTo(Integer.toString(System.identityHashCode(service.serverClassLoader())));
+        }
+    }
+
+    @Test
+    public void afterAnInterruptTheSessionStillCompilesUnderTheSessionLoader() throws Exception {
+        ClojureNreplService service = startedService();
+
+        try (Connection connection = new Connection(service.boundPort())) {
+            String session = connection.newSession();
+            // the session thread is replaced only when an evaluation is running
+            connection.sendOnly(Keyword.intern("op"), "eval", Keyword.intern("code"), "(Thread/sleep 60000)",
+                Keyword.intern("session"), session, Keyword.intern("id"), "long-running");
+            Object interrupted = null;
+            for (int attempt = 0; attempt < 100; attempt++) {
+                interrupted = connection.message(Keyword.intern("op"), "interrupt", Keyword.intern("session"), session,
+                    Keyword.intern("interrupt-id"), "long-running");
+                if (!String.valueOf(field(interrupted, "status")).contains("session-idle")) {
+                    break;
+                }
+                Thread.sleep(50);
+            }
+            assertThat(String.valueOf(field(interrupted, "status"))).as("interrupt answered %s", interrupted)
+                .doesNotContain("session-idle").doesNotContain("error");
+            String probe = connection.sessionValue(session, firstScriptClassLoaderAbove("(fn [])"));
+
+            assertThat(probe).isEqualTo(Integer.toString(System.identityHashCode(service.scriptClassLoader())));
+            assertThat(probe).isNotEqualTo(Integer.toString(System.identityHashCode(service.serverClassLoader())));
+        }
+    }
+
     private static void installEnforcement(Policy originalPolicy) throws Exception {
         Class<?> scriptingPolicy = Class.forName("org.freeplane.plugin.script.ScriptingPolicy");
         Method install = scriptingPolicy.getDeclaredMethod("installRestrictingPolicy");
diff --git a/freeplane_plugin_clojure/src/test/resources/freeplane/repl/middleware_test.clj b/freeplane_plugin_clojure/src/test/resources/freeplane/repl/middleware_test.clj
index cf41d2e5c7..dbe033b839 100644
--- a/freeplane_plugin_clojure/src/test/resources/freeplane/repl/middleware_test.clj
+++ b/freeplane_plugin_clojure/src/test/resources/freeplane/repl/middleware_test.clj
@@ -31,3 +31,87 @@
 
 (deftest wrap-permissions-passes-other-ops-without-a-refresh-function
   (is (= :handled ((middleware/wrap-permissions (fn [_] :handled)) {:op "describe"}))))
+
+(defn- empty-class-loader []
+  (java.net.URLClassLoader. (make-array java.net.URL 0)))
+
+;; The service always binds both vars before the server starts; the tests above
+;; exercise the refresh and run with a session class loader bound, as in production.
+(use-fixtures :each
+  (fn [run-test]
+    (binding [middleware/*session-class-loader* (empty-class-loader)]
+      (run-test))))
+
+(defn- with-context-class-loader-for-test
+  "Calls f with loader as the context class loader, restoring the original."
+  [loader f]
+  (let [thread (Thread/currentThread)
+        original (.getContextClassLoader thread)]
+    (try
+      (.setContextClassLoader thread loader)
+      (f)
+      (finally (.setContextClassLoader thread original)))))
+
+(deftest wrap-permissions-makes-the-session-loader-the-context-loader-for-describe-and-clone
+  (let [session-loader (empty-class-loader)
+        previous (empty-class-loader)
+        observed (atom [])
+        handler (middleware/wrap-permissions
+                 (fn [{:keys [op]}]
+                   (swap! observed conj [op (.getContextClassLoader (Thread/currentThread))])
+                   :handled))]
+    (with-context-class-loader-for-test
+      previous
+      (fn []
+        (binding [middleware/*session-class-loader* session-loader]
+          (is (= :handled (handler {:op "describe"})))
+          (is (identical? previous (.getContextClassLoader (Thread/currentThread))))
+          (is (= :handled (handler {:op "clone"})))
+          (is (identical? previous (.getContextClassLoader (Thread/currentThread)))))))
+    (is (= ["describe" "clone"] (mapv first @observed)))
+    (is (every? #(identical? session-loader (second %)) @observed))))
+
+(deftest wrap-permissions-restores-the-previous-loader-when-the-handler-throws
+  (let [session-loader (empty-class-loader)
+        previous (empty-class-loader)
+        handler (middleware/wrap-permissions
+                 (fn [_]
+                   (is (identical? session-loader (.getContextClassLoader (Thread/currentThread))))
+                   (throw (ex-info "handler failed" {}))))]
+    (with-context-class-loader-for-test
+      previous
+      (fn []
+        (binding [middleware/*session-class-loader* session-loader]
+          (is (thrown-with-msg? clojure.lang.ExceptionInfo #"handler failed" (handler {:op "clone"})))
+          (is (identical? previous (.getContextClassLoader (Thread/currentThread)))))))))
+
+(deftest wrap-permissions-restores-a-null-previous-loader
+  (let [session-loader (empty-class-loader)
+        handler (middleware/wrap-permissions
+                 (fn [_] (.getContextClassLoader (Thread/currentThread))))]
+    (with-context-class-loader-for-test
+      nil
+      (fn []
+        (binding [middleware/*session-class-loader* session-loader]
+          (is (identical? session-loader (handler {:op "describe"})))
+          (is (nil? (.getContextClassLoader (Thread/currentThread)))))))))
+
+(deftest wrap-permissions-without-a-session-loader-refuses-clone-eval-and-load-file-and-passes-describe
+  (doseq [op ["clone" "eval" "load-file"]]
+    (let [sent (atom [])
+          handled (atom 0)
+          tr (transport/fn-transport (fn [_]) (fn [response] (swap! sent conj response)))
+          handler (middleware/wrap-permissions (fn [_] (swap! handled inc)))]
+      (with-out-str
+        (binding [*err* *out*
+                  middleware/*refresh-permissions* (fn [])
+                  middleware/*session-class-loader* nil]
+          (handler {:op op :id "1" :transport tr})))
+      (is (zero? @handled) op)
+      (is (= 1 (count @sent)) op)
+      (is (= #{:done :error} (:status (first @sent))) op)
+      (is (re-find #"session-class-loader" (:err (first @sent))) op)))
+  (binding [middleware/*session-class-loader* nil]
+    (let [previous (.getContextClassLoader (Thread/currentThread))]
+      (is (= :handled ((middleware/wrap-permissions (fn [_] :handled)) {:op "describe"})))
+      (is (identical? previous (.getContextClassLoader (Thread/currentThread)))))))
```
