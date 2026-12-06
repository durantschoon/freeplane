# Clojure & Rama Integration TODO

Tracking work to bring Clojure scripting and optional Rama support to upstream-ready state.

**Current state (2026-11-21):** Phases 1-3 done. `freeplane_plugin_clojure` depends only on
`org.clojure:clojure:1.12.2`, runs through `GenericScript` via JSR-223 with all script bindings
(`node`, `c`, `logger`, `ui`, ...), reads scripts safely, compiles once per binding set, auto-aliases the `fp` helper namespace, checks the Clojure floor at load, and has 56 passing tests (plus 30 `clojure.test` tests inside the runner). Stage history: `docs/stages/`. Clojure execution is
intended via JSR-223 (`ClojureScriptEngine` + SPI) through `GenericScript`. Rama is bundled
into the Clojure plugin as both runtime and demo (`rama_hello.clj`) — that coupling is wrong
for production. Activator, preferences, and several config properties are stubbed or unused.

**Branches:** Work lives on `clojure-plugin` (fork `durantschoon/freeplane`), based on
`upstream/1.13.x`. `1.12.x`/`1.13.x` track upstream unchanged. Personal branding is kept as
`private-extensions/patches/branding.patch`. Pre-cleanup history is tagged
`archive/1.12.x-pre-cleanup` and `archive/feature-clojure-integration`.

**Where to work:** all code changes are commits on `clojure-plugin` in this fork; that branch
becomes the upstream PR. `private-extensions/` (separate private repo, gitignored here) holds
only private material: branding patch, product notes, experimental scripts, `bb` helpers
(`bb status`, `bb brand`/`bb unbrand`, `bb test`, `bb build`, `bb run`).

**Build note:** a JRE-only Java breaks the Gradle toolchain (`does not provide ... JAVA_COMPILER`);
point `JAVA_HOME` at a full JDK and pass
`-Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$JAVA_HOME`.

## Roadmap

| Phase | Scope | Sections |
|---|---|---|
| 0 — Cleanup | Branch off 1.13.x, drop stashes/old branches, branding out of tree | done |
| 1 — Correct Clojure plugin | Plain `org.clojure:clojure`, binding fix, single JSR-223 path, build metadata | A0, A1 — done (stages 01-02) |
| 2 — Safety and settings | Safe reading, compile cache decision, preferences + translations | A2 — done (stages 03-05) |
| 3 — Developer experience | Helper ns, proxy-API examples, `.clj` highlighting, GenericScript test, docs | A3, A4 — done (stages 06-10) |
| 4 — Upstream PR | Clojure plugin only, against `1.13.x` | — |
| 5 — Rama plugin | Separate optional plugin, managed runtime, module registry, facade | Part B |
| Later | nREPL (C1, stage 11 proposed), add-on JARs, editor actions | Part C |

Each phase: extract logic into testable classes first, test it, then wire it in (see `CLAUDE.md`).
Check fit with upstream 1.13.x scripting additions (MCP, script AI calls) during Phase 1.

**Compatibility fences** (formerly "version fences"; principle for every external dependency we don't control: Clojure, Freeplane's API,
Rama, other libraries, the JVM). Reviewed by Fable and renamed 2026-11-21.
0. *Three numbers per dependency*: floor (minimum supported), built-against, tested-up-to.
1. *Floor*: checked once at load, against the runtime that will execute the code. On failure, disable only
   ourselves, with a visible reason; never break host startup.
2. *Gate*:
   - Probe capabilities first, e.g. `(resolve 'clojure.core/parse-long)` or does the method exist; bind wrappers once.
   - Use version numbers only where people think in versions (`(fp/require-clojure "1.12")`,
     `(fp/require-freeplane c "1.13")`) or where behaviour can't be probed.
3. *Accrete-only on our side*: our API only grows, error data included. Deprecate with a one-time warning and
   never remove; a true break gets a new namespace (`...v2`).
4. *Known-version (quirks) table*: version *ranges* (`:introduced`, `:fixed-in`) per evidence-backed issue,
   listing operations to disable. Each entry has a test. A CI check fails on stale entries (fixed at or below the floor).
5. *Tested-up-to*: newer than tested means warn once, never block. Unknown versions inside the range run silently.
6. *Observable and overridable*: structured `ex-info` errors (`:fence :dependency :found :needed :evidence`),
   a diagnostics call, one log line per fence that fires, and a user override.

Parse versions numerically, and order pre-releases/SNAPSHOTs before their release. Freeplane's `compareTo`
ignores the release type; use `isFinal()`. Degrade only when the result would be identical; otherwise fail, at
load rather than mid-render. Don't shadow or re-export what we can't control.

**Phase 3 decisions (human, 2026-11-21):**
- Keep one Clojure runtime per script, and measure it.
- Fix `GenericScript` to pass script-context variables (`args` etc.), as its own commit.
- Drop `.clj` highlighting, the jsyntaxpane dependency, and copying examples into the Scripts menu.
- The helper namespace is `freeplane.script`, aliased `fp`. It takes explicit `node`/`c`, and writes only through
  `org.freeplane.api` (never `getDelegate()`).
- Clojure cannot be used for formulas; they are Groovy-only.

**Architecture goal:** three layers — Clojure runtime, optional Rama runtime, optional
mind-map bridge — not one plugin doing everything.

```
freeplane_plugin_script  →  GenericScript (.clj)
freeplane_plugin_clojure →  Clojure + JSR-223 only
freeplane_plugin_rama    →  Rama lifecycle + module registry + script facade (optional)
```

---

## Part A — Clojure plugin (`freeplane_plugin_clojure`)

### A0 — Correctness and integration

- [x] **Fix binding mismatch in `ClojureScriptEngine`** (stage 02: all ENGINE/GLOBAL bindings that are valid symbols are let-bound; eval in ns `user`)
  - `GenericScript` binds `node` and `c` (controller proxy), not `script-context`.
  - Engine should read `c` first, fall back to `script-context` for compatibility.
  - File: `freeplane_plugin_clojure/.../ClojureScriptEngine.java`

- [x] **Resolve duplicate execution paths** (stage 02: JSR-223 only, `ClojureScript.java` deleted)
  - Choose one: JSR-223 via `GenericScript` (recommended) OR dedicated `ClojureScript` in `ScriptingEngine.compile()`.
  - If JSR-223 only: delete `ClojureScript.java` to avoid two semantics.
  - If dedicated path: wire `.clj` in `ScriptingEngine` like Groovy and remove redundant engine duplication.

- [x] **Clean stale JARs in plugin lib directory** (stage 01: `copyOSGiJars.doFirst` deletes the lib dir; runs only when the task is not up to date)
  - `copyOSGiJars` appends without cleaning; old `clojure-1.10.3.jar` can coexist with Rama's `clojure-1.12.2.jar`.
  - Clean `BIN/plugins/org.freeplane.plugin.*/lib/` before copy, or delete plugin lib dir on rebuild.

- [x] **Revert local/personal changes before upstream**
  - Branding moved to `private-extensions/patches/branding.patch` (`bb brand` / `bb unbrand`).

### A1 — Dependencies and build metadata

- [x] **Use explicit Clojure dependency (decouple from Rama)** (stage 01: `org.clojure:clojure:1.12.2`; `rama_hello.clj` kept in private-extensions)
  - Replace `com.rpl:rama` in this module with `org.clojure:clojure` (1.11.x conservative or 1.12.x current).
  - Remove Rama-specific Maven repos from `freeplane_plugin_clojure/build.gradle`.
  - Remove `rama_hello.clj` from shipped scripts; relocate to `freeplane_plugin_rama` examples.

- [x] **Fix stale `bundleExports`** (stage 01)
  - Remove export of deleted package `org.freeplane.plugin.clojure.proxy`.
  - File: `freeplane_plugin_clojure/build.gradle`

- [x] **Fix broken javadoc task sources** (stage 01: javadoc task removed until there is an API to document)
  - References deleted `ClojureScriptBaseClass.java` and `ClojureStaticImports.java`.
  - Point at existing API surface or disable until proxy/helpers exist.

- [x] **Align reported Clojure version** (stage 01: `CLOJURE_VERSION`, checked against `(clojure-version)` in tests)
  - `ClojureScriptEngineFactory.getLanguageVersion()` must match the pinned dependency.
  - Share version constant with tests.

- [x] **Remove committed `.class` files if any reappear** (none on `clojure-plugin`)
  - Feature branch briefly had `.class` files under `src/main/java/`; keep source-only.

### A2 — Security, caching, and configuration

- [x] **Use safe reading instead of bare `read-string`** (stage 03: every form read with `*read-eval*` false; stray parens are errors; error lines reach the script editor)
  - Wrapped script eval uses `clojure.core/read-string` (reader macros, injection risk).
  - Prefer `load-string` with `*read-eval*` false or `clojure.tools.reader` with `:read-eval false`.

- [x] **Implement or drop `Compilable`** (stage 04: implemented; compiled once per binding-name set, syntax errors at compile time; `user` ns set up once)
  - `ClojureCompiledScript.eval()` re-runs full eval; no real compile cache.
  - Either compile once to `IFn` and reuse, or remove `Compilable` and document interpret-on-run.

- [x] **Wire preferences and defaults** (stage 05: removed; no key was read, and each duplicated `GenericScript` or described ClojureScript; Activator emptied)
  - `defaults.properties` and `preferences.xml` exist but nothing reads them.
  - `Activator` has TODOs; restore minimal `ClojurePluginRegistration`:
    - load defaults into option panel (mirror `ScriptingRegistration.addPropertiesToOptionPanel()`)
    - honor or remove: `clojure_script_enabled`, `clojure_script_cache_size`, `clojure_script_timeout`, `clojure_script_security_enabled`

- [x] **Add translation keys** (not needed after stage 05)
  - `plugins/Clojure/...` keys in `preferences.xml` need entries in `Resources_en.properties` (and format_translation).

### A2.1 — Follow-ups found in Phases 1-2

- [ ] **Stale jars still reach the plugin lib dir.** The root `copyOSGiJars` copies `build/libs/*.jar` except the
  current version, so an old `freeplane_plugin_clojure-<old>.jar` left in `build/libs` is redeployed (seen
  2026-11-20; fixed locally with `:freeplane_plugin_clojure:clean`). The plugin's `doFirst` delete also skips when
  the task is up to date. The same exclude affects every plugin (`BIN/plugins/org.freeplane.plugin.script/lib/` has
  a stale `plugin-1.12.15.jar`); consider raising upstream instead of patching it in this plugin.
- [ ] Line numbers are exact for top-level forms only; an error deep inside a multi-line form reports the form's line.
- [ ] The per-script cache of compiled functions is unbounded (one entry per distinct binding-name set; small in practice).

### A3.1 — Follow-ups found in Phase 3

- [x] **Manual preflight in the running app** (passed, Durant, 2026-12-05: all five items of the
  `freeplane_plugin_clojure/README.md` checklist, run from the Scripts menu in the Mac source build at `35144f8a74`,
  JDK 21, `ProtonMetaMap.mm` open: `examples/hello.clj` output shown; `examples/basic.clj` undone by one Ctrl+Z;
  two scripts do not share `def`s and a `let` binding stays inside its script; a syntax error on line 3 is reported
  at line 3; `(fp/compatibility c)` shows the running Clojure and Freeplane versions under `:found`). Earlier
  machine evidence: stage 12's in-app acceptance (bundle loads, Scripting switches enforced) and the
  private-extensions Babashka client (`fp` calls, output and one undo over nREPL).
- [ ] **Measure per-script runtimes in the app.** Each loaded script gets its own Clojure runtime (`ScriptClassLoader`
  parent can't see Clojure). Startup was ~110-135 ms in a warm JVM (Fable); memory not yet measured.
- [ ] **`@ExecutionModes` menu placement for `.clj`.** `ScriptMetaData` regex-matches whole file text regardless of
  language, so a `;;` comment should work. Unverified in the app.
- [ ] **No same-script `import`.** All forms compile as one fn, so `(import ...)` can't affect later symbols. The guide
  says to use fully qualified names. A future engine change could hoist leading `ns`/`import`/`require` forms.
- [ ] **Private tutorials are wrong.** `private-extensions/docs/CLOJURE_TUTORIAL.md` (Clojure formulas, `.setStyle`) and
  `CLOJURE_ETL_TUTORIAL.md` (`.children`, `.setAttr`) predate `fp`. Rewrite them on `fp` and the README.
- [ ] **How users get the examples.** They are no longer copied into the Scripts menu; decide whether to ship them in
  docs, an add-on, or a "copy examples" action.
- [ ] `attrs` keeps the first value for repeated attribute names; add an all-values variant if needed.

### A3 — API, examples, and developer experience

- [x] **Fix example scripts to use proxy API** (stage 10: `examples/{hello,basic,etl_sum}.clj` on `fp`, compiled by `ExamplesCompileTest`; no longer copied into the Scripts menu)
  - Prefer `c` controller and proxy methods over raw Java interop (`.getChildren`, `.getText` on node).
  - Files: `clojure/basic.clj`, `clojure/advanced.clj`, `clojure/hello.clj`

- [x] **Ship helper namespace** (stages 07, 09: `freeplane.script`, auto-aliased `fp`; accrete-only; fences in `freeplane.script.fences`, stage 06)
  - Add `freeplane.clojure` (or `freeplane.script`) ns with common requires and idiomatic wrappers.
  - Auto-require in engine wrapper so scripts get same globals as Groovy (`logger`, `ui`, `textUtils`, etc.).

- [x] **Syntax highlighting for `.clj`** (dropped: script editor is hard-wired to `text/groovy`; jsyntaxpane dependency removed in stage 10)
  - Register with jsyntaxpane (already a plugin dependency).

- [x] **Document Clojure scripting** (stage 10: `freeplane_plugin_clojure/README.md`)
  - Short guide: bindings (`node`, `c`), menu discovery, `@ExecutionModes` convention, user script dirs.

### A4 — Clojure testing

- [x] **Update `ClojureTestRunner` after Rama decoupling** (stage 01: Rama tests replaced by a Rama-absent test)
  - Remove Rama load / version assertions from clojure plugin tests.
  - Test Clojure version against explicit dependency only.

- [x] **Add Java integration test via `GenericScript`** (stage 08: `ClojureGenericScriptTest`; plus upstream fixes for context variables and in-memory sources)
  - Execute minimal `(+ 1 2)` on `.clj` with mock node; no full Swing/OSGi if avoidable.

### A5 — Target Clojure module shape

```
freeplane_plugin_clojure/
  Activator.java
  ClojurePluginRegistration.java    # preferences + defaults only
  ClojureScriptEngine.java          # JSR-223, fixed bindings, safe read
  ClojureScriptEngineFactory.java
  META-INF/services/javax.script.ScriptEngineFactory
  resources/
    clojure/freeplane/script.clj    # helper ns
    examples/*.clj                  # not copied to BIN/scripts by default
  build.gradle                      # org.clojure:clojure only
```

Script execution stays in `freeplane_plugin_script` via `GenericScript`. The Clojure plugin
is a **language runtime + configuration**, not a second scripting framework.

---

## Part B — Rama plugin (`freeplane_plugin_rama`) — do Rama right

Rama is a **long-lived stream-processing runtime** (clusters, modules, depots, topologies).
Freeplane is a **desktop app with optional scripts**. Rama must be a **managed OSGi service**,
not `launch-ipc!` inside a menu script.

### Why the current demo is wrong

`rama_hello.clj` calls `(rama/launch-ipc! {:modules [MyModule]})` inside a script. Problems:

| Issue | Why it matters |
|---|---|
| Cluster per script run | Expensive, racy, leaks if script errors before close |
| `defmodule` in menu scripts | Modules belong in a registry, not ad hoc eval |
| No OSGi lifecycle | Cluster must start/stop with app or explicit user action |
| No security boundary | Rama runs arbitrary stream logic; must not inherit permissive defaults silently |
| 108MB+ on every install | Only Rama users should pay the cost |

**Rule:** user scripts never call `launch-ipc!` directly in production.

### B0 — Module setup

- [ ] **Create `freeplane_plugin_rama` subproject**
  - Add to `settings.gradle`.
  - `implementation project(':freeplane')`
  - `implementation project(':freeplane_plugin_script')`
  - `implementation project(':freeplane_plugin_clojure')`
  - `lib 'com.rpl:rama:1.3.0'` (pin version)
  - Maven repos: Maven Central + `https://nexus.redplanetlabs.com/repository/maven-public-releases`
  - OSGi: `Require-Bundle: org.freeplane.core`; import script + clojure packages

- [ ] **Remove Rama from `freeplane_plugin_clojure`**
  - Delete `rama` deps, repos, `rama_hello.clj`, Rama tests from clojure module.
  - Ensure exactly one Clojure version on classpath (explicit dep in clojure plugin; rama plugin uses same).

- [ ] **Clean plugin lib dir on build** (shared with Part A)

### B1 — Managed runtime service

- [ ] **Define `RamaRuntimeService` interface (Java)**
  ```java
  boolean isRunning();
  void startLocalCluster();
  void stopLocalCluster();
  void registerModule(Object moduleVar);   // or Class<?> / namespace name
  Object foreignDepot(String moduleName, String depotName);
  // optional: connectExternalCluster(URI or config path)
  ```

- [ ] **Implement `RamaRuntimeServiceImpl`**
  - Owns **one** IPC handle (`Closeable ipc`), not one per script.
  - Lazy start on first use OR when preference `rama_auto_start=true`.
  - Synchronized start/stop; idempotent.

- [ ] **Register OSGi service in `Activator`**
  - `context.registerService(RamaRuntimeService.class.getName(), impl, props)`
  - On `stop()`: call `stopLocalCluster()` and release resources.

- [ ] **Wire application lifecycle**
  - Register `ApplicationLifecycleListener.onApplicationStopped()` → stop cluster.
  - Mirror pattern in `ScriptingRegistration.registerInitScripts()`.

- [ ] **`RamaClojureBridge` (Java ↔ Clojure interop)**
  - Invoke `com.rpl.rama/launch-ipc!`, `foreign-depot`, `append!` via `clojure.lang.IFn`.
  - Keep Rama-specific Clojure calls out of user scripts.

### B2 — Module registry

Modules must not be defined inside one-off menu scripts.

- [ ] **Define module search paths**
  ```
  ~/.freeplane/rama/modules/           # user modules
  BIN/rama/modules/                    # shipped examples (optional)
  {addon}/modules/                     # script add-on private dirs
  ```

- [ ] **Module loader at cluster startup**
  - Scan paths for `.clj` namespaces or precompiled module JARs.
  - `require` each ns; collect `defmodule` vars.
  - Pass module set to single `launch-ipc!` call.

- [ ] **Ship example module** (relocate from `rama_hello.clj`)
  - `resources/modules/examples/hello_module.clj` with `defmodule` only.
  - Separate demo script calls facade, not `launch-ipc!`.

- [ ] **Document production path**
  - IPC + interpreted `defmodule` = **dev/demo only**.
  - Production Rama = precompiled module JARs (Rama's normal workflow); plan add-on packaging later.

### B3 — Script-facing facade

- [ ] **Implement `freeplane.rama.facade` namespace**
  - `(rama/append! module-name depot-name value)`
  - `(rama/query module-name query-spec ...)` (when needed)
  - Delegates to `RamaRuntimeService`; auto-starts cluster if permitted.

- [ ] **Expose `rama` binding in Clojure scripts when plugin present**
  - Option A: new `IScriptBindingContributor` hook in script plugin (cleanest).
  - Option B: Clojure engine looks up `RamaRuntimeService` OSGi service and adds binding.
  - If service absent: clear error ("install Rama plugin"), not silent failure.

- [ ] **Rewrite demo script**
  ```clojure
  ;; user script — no launch-ipc!
  (rama/append! "HelloModule" "*in-depot" (str "From node: " (.text node)))
  ```

### B4 — Connection modes and preferences

- [ ] **Add `defaults.properties` + `preferences.xml`**
  - `rama_mode` = `disabled` | `ipc` | `external` (default: `disabled`)
  - `rama_auto_start` = false
  - `rama_modules_path` = user path override
  - `rama_external_config` = path/URI for external cluster (Phase B+)

- [ ] **Register preferences via `RamaPluginRegistration`**
  - Mirror `ScriptingRegistration.addPropertiesToOptionPanel()`.
  - Add English translation keys (+ format_translation).

- [ ] **IPC mode (Phase A)**
  - Single in-process cluster in JVM.

- [ ] **External cluster mode (Phase B+)**
  - Connect via config; no `launch-ipc!`; foreign depots against remote cluster.

### B5 — Security and permissions

Rama is heavier than `node.setText`. Separate permission tier:

- [ ] **Define `RamaScriptPermission` enum**
  - `NONE` — default; Rama API unavailable
  - `USE_EXISTING` — append/query only on running cluster
  - `ADMIN` — start/stop cluster, register modules

- [ ] **Enforce in facade**
  - Menu scripts: `USE_EXISTING` max unless user opts in.
  - Init scripts / signed add-ons: configurable.
  - Do not expose raw `launch-ipc!` to untrusted scripts.

- [ ] **Integrate with `ScriptingPermissions` or parallel check**
  - Rama disabled by default in preferences.

### B6 — Optional mind-map bridge (product feature)

Only if goal is "maps drive Rama streams", not just "Rama callable from scripts":

- [ ] **Node attribute conventions** (e.g. `rama-depot`, `rama-module`)
- [ ] **Menu action: sync selection → depot**
- [ ] **Query results → child nodes** (topology output back into map)
- [ ] **Keep stream logic in Rama modules; UI wiring in Freeplane**

### B7 — Rama testing

- [ ] **Move Rama tests to `freeplane_plugin_rama`**
  - `ClojureTestRunner` + `clojure.test` for namespace load, version.
  - `RamaRuntimeServiceTest`: start/stop, no leak on double-start.

- [ ] **Integration test (optional, slow)**
  - IPC append → topology receives value.
  - Gate behind Gradle property: `-PramaTests`.

- [ ] **Remove Rama assertions from clojure plugin tests**

### B8 — Target Rama module shape

```
freeplane_plugin_rama/
  src/main/java/org/freeplane/plugin/rama/
    Activator.java
    RamaPluginRegistration.java
    RamaRuntimeService.java
    RamaRuntimeServiceImpl.java
    RamaClojureBridge.java
    RamaScriptPermission.java
  src/main/resources/org/freeplane/plugin/rama/
    defaults.properties
    preferences.xml
    modules/examples/hello_module.clj
    clojure/freeplane/rama/facade.clj
  src/test/java/...
    RamaRuntimeServiceTest.java
    ClojureTestRunner.java
  build.gradle
```

### B9 — Rama rollout phases

| Phase | Deliverable |
|---|---|
| **A — Infrastructure** | Separate plugin, `RamaRuntimeService`, start/stop lifecycle, example module, one menu script via facade |
| **B — Script API** | `rama` binding, preferences, security tier, external cluster config stub |
| **C — Map integration** | Node attributes, sync actions, query → nodes (if product goal) |
| **D — Production Rama** | Precompiled module JAR workflow, add-on packaging, real cluster docs |

---

## Part C — Other future work

### C1 — nREPL server (proposed stage 11)

Written 2026-11-30 after a day of driving the open map through the 1.13 AI
plugin's MCP server, which runs Groovy only (`text/x-freeplane-script-groovy`
is a constant in `freeplane_plugin_ai`). Clojure needs its own live channel,
and it should serve two clients at once: Durant at a REPL prompt (CIDER from
Spacemacs, or `clj -M -m nrepl.cmdline --connect`) and an agent evaluating
forms programmatically. One socket replaces the MCP-plus-Groovy path for
Clojure work.

**Prerequisite:** the plugin bundle loads in the running app (orb-guix entry
`ps-1x06`, the manual preflight). Do that first; this stage builds on it.

- [x] **Dependency** (stage 11: `nrepl/nrepl` 1.8.0, `cider/cider-nrepl` 0.64.1 from Clojars). `nrepl/nrepl` (EPL) as a `lib` in
  `freeplane_plugin_clojure/build.gradle`, bundled like `org.clojure:clojure`.
- [x] **CIDER is the primary client** (stage 11: bundled, preference `clojure_nrepl_cider_middleware`) (Durant, Spacemacs, 2026-11-30). Plain
  nREPL gives CIDER evaluation and the REPL buffer but not completion,
  docs or stacktrace navigation; those need `cider/cider-nrepl` middleware
  on the server side. **Decision (Durant, 2026-11-30): bundle it.**
  `cider/cider-nrepl` (EPL, current 0.5x line; check the version CIDER in
  Spacemacs expects) goes in as a `lib` next to `nrepl`, loaded only when
  the preference `clojure_nrepl_cider_middleware` is true (default false).
  When on, the service starts the server with
  `(nrepl.server/default-handler #'cider.nrepl/cider-middleware)`; when
  off, with the plain default handler. Requiring `cider.nrepl` is slow and
  must happen on the service thread, never on the EDT. Note the plugin jar
  grows by the middleware's transitive deps (orchard, compliment, etc.);
  acceptable for a dev-only feature, revisit before the upstream PR. The
  port file default is `<userfpdir>/nrepl-port`, and the port shows in the
  Freeplane log.
- [x] **`ClojureNreplService`** (stage 11; `start()` is asynchronous on the EDT, the log line is the signal) (plain class, no OSGi, testable):
  `start(bindAddress, port)`, `stop()`, `isRunning()`, `boundPort()`.
  Refuses any bind address that is not loopback. `port 0` means ephemeral.
  Writes the bound port to `<userfpdir>/nrepl-port` on start and deletes it
  on stop, so a client can find it without reading the log.
- [x] **Activator wiring** (stage 11). Start on plugin activation when preference
  `clojure_nrepl_enabled` is true (default false); port from
  `clojure_nrepl_port` (default 7888); stop on deactivation. Preference page
  entries plus `Resources_en.properties` keys; the label says plainly that
  the REPL runs with the user's rights and is for development.
- [x] **`freeplane.repl` namespace** (stage 11; the permission middleware is `freeplane.repl.middleware`, loaded only by the server) so a session has what scripts get from
  `GenericScript` bindings, resolved per call rather than captured:
  `(controller)`, `(current-map)`, `(current-node)`, `(selected-nodes)`,
  `(on-edt f)` (`SwingUtilities.invokeAndWait`; every mutation goes through
  it), `(transaction! name f)` (one undo step via the controller's undo
  transaction). Auto-alias `fp` (`freeplane.script`) in the REPL `user` ns
  the way scripts get it.
- [x] **Permissions decision (human, Durant, 2026-11-30): run each
  evaluation under the Scripting page's permission set.** A REPL form gets
  exactly what a Scripts-menu script would get at that moment, re-read before
  every form; the REPL preference, loopback binding and OS user are not the
  gate. Rationale, the enforcement mechanism, the two public methods this
  adds to `ScriptClassLoader`, and the sub-decisions (no Ask dialog per form)
  are `docs/DECISIONS.md` D-001; the stage 11 prompt carries the design.
  `private-extensions/docs/FREEPLANE_PERMISSIONS.md` names the switches.
- [x] **Tests** (stage 11: 76 JUnit incl. 37 `clojure.test`; the enforcement test skips without a `SecurityManager`, see the report's hang diagnosis) (`ClojureNreplServiceTest`, Java 8): starts on an ephemeral
  port; an nREPL client evaluates `(+ 1 2)` and gets `3`; `stop()` closes the
  port and removes the port file; a non-loopback bind throws before any
  socket opens; with the middleware preference on, a `describe` op lists
  `complete` among the server's ops, and with it off it does not. A `clojure.test` for `freeplane.repl` with a stub controller.
- [x] **Decide where nREPL's own code runs (human).** (Durant, 2026-12-02: two loaders, `docs/DECISIONS.md` D-001a; stage 12 implements it and adds the in-app acceptance.) Under D-001 the server's socket code
  compiles under the same restricted loader as REPL forms, so with "Permit network
  operations" off the server cannot accept connections. Either document network-on as a
  precondition in `FREEPLANE_PERMISSIONS.md`, or give nREPL and CIDER their own
  `ScriptClassLoader` with the permissive set and keep sessions on the restricted one
  (coordinator's recommendation; a D-001 amendment and a small stage). Stage 11 report,
  Open question 1.
- [x] **Agent client and first use** (private-extensions, not the fork): (done 2026-12-04 in private-extensions: `scripts/freeplane_nrepl.clj`, `bb nrepl`; `scripts/tidy_problem_stack.clj` run through it in the in-app acceptance, one undo step)
  `scripts/freeplane_nrepl.clj` for Babashka (`bencode.core` is built in),
  sending one form and printing the value; then
  `private-extensions/scripts/tidy_problem_stack.groovy` ported to Clojure as
  the acceptance run.
- [ ] **Acceptance.** (automated half done: the fork's `acceptance/nrepl_in_app.py` and private-extensions' `bb nrepl-acceptance` pass in the running app, 2026-12-02/04; `FREEPLANE_PERMISSIONS.md` lists both switches; the Spacemacs half below is still Durant's) `cider-connect-clj` from Spacemacs (`, s c` in the
  Clojure layer, holy-mode: `M-x cider-connect-clj`) to the port;
  `(fp/text (repl/current-node))` returns the selected node's text; the
  ported tidy script, sent by the Babashka client, hides attributes, sets the
  child gaps and bolds entries in one undo step; with the middleware on,
  completion and `cider-doc` work in the connected buffer;
  `FREEPLANE_PERMISSIONS.md` lists both switches. Decide at Phase 4 whether nREPL stays in the
  upstream PR or ships only on the fork.

- [x] **nREPL server** landed (stage 11, dev-only, preference-gated); manual acceptance, the agent client and the loader decision remain — see C1
- [ ] **Clojure add-on JAR support** via existing script classpath machinery
- [ ] **Dedicated Clojure script editor actions** only if JSR-223 + generic script editor is insufficient

### C2 — Scripts run in a second Clojure runtime (found 2026-12-04)

Found while building the LLM edit state in private-extensions
(`docs/LLM_EDIT_STATE.md` there, "Found while building"). `GenericScript`
runs a `.clj` script with the context class loader set to a
`ScriptClassLoader` whose parent is the **script** plugin's bundle, which
cannot see `org.clojure`, and whose URL list includes every plugin's `lib/`
directory (`ScriptingConfiguration` adds `plugins/*/lib/*.jar`). The classes
Clojure compiles for the script are defined by a `DynamicClassLoader` under
that loader, so they resolve `clojure.lang.*` from
`plugins/org.freeplane.plugin.clojure/lib/clojure-1.12.2.jar`: a second
runtime. Probe from a REPL: `clojure.lang.RT` loaded through such a class's
loader is not `identical?` to the REPL's (code source `file:.../lib/clojure-1.12.2.jar`
vs `bundle://3`). The nREPL service's loaders are parented on the Clojure
plugin's bundle (D-001a) and use the bundle's copy.

Consequences: `freeplane.script` is loaded twice (startup cost, memory);
namespaces and vars defined by scripts are invisible to nREPL sessions and
the other way round; `fp` state cannot be shared between the two.

- [ ] **Reproduce in a test**: a `GenericScript`-run `.clj` that defines a
  namespace, then `Namespace.find` from the plugin's runtime returns null.
- [ ] **Fix**: compile and run scripts under a loader parented on the Clojure
  plugin's bundle loader, as the nREPL service already does, keeping a
  `ScriptClassLoader` with the effective `ScriptingPermissions` in the chain
  so `ScriptingPolicy` still applies (D-001). Candidates: bind
  `Compiler/LOADER` in `ClojureCompiledScript.eval` to a `DynamicClassLoader`
  over a per-execution `ScriptClassLoader.createClassLoader(bundleLoader)`
  with `applyPermissions(context.getEffectivePermissions())`; or exclude the
  Clojure jar from the script classpath and export `clojure.*` from the
  bundle so the script loader's parent-first lookup finds it.
- [ ] **Measure** startup and first-script time before and after; then the
  `fp` namespace is loaded once.

### C3 — The bundle's Clojure compiles every namespace from source (found 2026-12-04)

Found from a CIDER `ClassCastException` on `clojure.pprint.PrettyFlush`
(`DynamicClassLoader@5791d9bf` vs `BundleClassLoader`). `RT.load` uses a
namespace's AOT `__init.class` only when its URL's `lastModified` is strictly
greater than the `.clj`'s. Knopflerfish `bundle://` URLs report one time for
every entry (`1796422487604` for both `clojure/pprint__init.class` and
`clojure/pprint.clj`), so `clojure.core`, `clojure.string`, `clojure.walk`,
`clojure.pprint` and the rest compiled from source on every start. For
`clojure.pprint` that breaks printing: the source-compiled `definterface`
defines a second `PrettyFlush` in a `DynamicClassLoader`, while `proxy` finds the
AOT `proxy$java.io.Writer$IDeref$PrettyFlush$4923d848` in the jar by name, which
implements the bundle's `PrettyFlush`; `(instance? PrettyFlush writer)` is
false and `pprint` throws. Probed live over nREPL 2026-12-04. Workaround until
deployed: `(setq cider-print-fn 'pr)`.

- [x] **Fix**: `JarTimestampResourceLoader` sits between the bundle loader and
  the nREPL service's two `ScriptClassLoader`s. It returns the bundle's URL with a
  connection whose `getLastModified` is the entry time from
  `plugins/org.freeplane.plugin.clojure/lib/*.jar` (the class entries are a
  minute newer than the sources), and whose stream is the bundle's, opened
  privileged. It defines no classes, so there is still one runtime. Unit tests:
  `JarTimestampResourceLoaderTest`.
- [x] **Fix, part 2**: the timestamps alone left `clojure.main`, `clojure.edn`,
  `clojure.walk`, `clojure.spec.alpha` and others compiled from source. An AOT
  namespace's `ns` form runs its requires under `with-loading-context`, which
  binds `Compiler/LOADER` to the namespace's defining loader, the bare bundle
  loader, so those loads never reach `JarTimestampResourceLoader`.
  `BundleLoadRedirect` wraps the `:redef` var `clojure.core/load`: a load whose
  base loader is the bundle loader runs with `Compiler/LOADER` bound to a
  `DynamicClassLoader` over `JarTimestampResourceLoader`. The service installs it
  through `RT.var` before anything touches `clojure.java.api.Clojure`, whose
  static init runs `RT.doInit` and requires `clojure.core.server`, and it is Java
  so that no source compile (and no macro spec check, which loads
  `clojure.spec.alpha`) runs first. Unit tests: `BundleLoadRedirectTest`.
- [x] **In-app check** (2026-12-04, worktree build): 23 `clojure.*` namespaces
  are defined by the bundle loader, `(instance? PrettyFlush writer)` is true and
  `(clojure.pprint/pprint {:a 1 :b [1 2 3]})` prints. Two remain from source:
  `clojure.core.specs.alpha`, which ships no AOT classes, and `clojure.string`,
  which `clojure.java.io` requires while `RT`'s static initializer is still
  loading `clojure.core`, before `load` can be wrapped. It defines only
  functions, so the double-definition failure cannot reach it.
- [ ] **Scripts** (C2) get the same loader once they run on the bundle's runtime.

---

## Done (already in tree)

- [x] Phase 0 cleanup: `clojure-plugin` branch on `upstream/1.13.x`; stashes and
  `feature/clojure-integration` removed (tagged `archive/*`); editor caches untracked

- [x] `freeplane_plugin_clojure` module in `settings.gradle`
- [x] OSGi plugin build (`pluginJar`, `copyOSGiJars`, bundle activator)
- [x] `ScriptingConfiguration.addClasspathForOsgiPlugins()` for SPI discovery
- [x] JSR-223 factory + SPI registration
- [x] `copyClojureScripts` → `BIN/scripts/`
- [x] `ClojureTestRunner` bridging JUnit to `clojure.test` (needs Rama decoupling)
- [x] `rama_hello.clj` IPC spike proving classpath + basic append works (to be refactored, not kept as-is)
