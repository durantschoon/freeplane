horizon: Live REPL milestone (CHARTER.md): CIDER from Spacemacs and a Babashka client both evaluate against the selected node in the running Mac app with Scripting permissions enforced, both switches listed in FREEPLANE_PERMISSIONS.md; stages 12-14, about 3 working days; this seal is rolled (resolved and resealed) when stage 12 merges.

Sealed 2026-12-02 by the coordinator (Claude Fable 5.1) before stage 12 launched. Anchors from calibrate.py on 2026-12-02: env-tooling 0.35 (n=63), hidden-coupling 0.16 (n=60), spec-gap 0.30 (n=102), dep-surprise 0.10 (n=4), data-shape 0.31 (n=59), scope-growth 0.06 (n=38); overall Brier 0.164, coverage 38%, unmodeled pivots 82% `overlooked`.

## fc-12-a
- outcome: 1
- evidence: REPORT (first attempt): "`${=G} build -x test` failed twice ... in `:freeplane:check_translation`: `Resources_en.properties requires formatting`"; executor BLOCKED. The named mechanisms (packaging tasks, daemon heap, wrapper) were not the cause; a stage 11 leftover was. Scored as a hit on the falsifiable core (build fails outside the allow-list), mechanism miss noted.
- category: env-tooling
- observation: "The full `build -x test` in the fresh worktree fails or has to be abandoned for a reason outside the allow-list (framework packaging tasks such as launch4j/exe or freeplane_mac, the Gradle daemon capped at 1200 MB by the global _JAVA_OPTIONS, or wrapper copy problems), so the executor cannot produce its own BIN and either blocks or deviates to an overlay on the main checkout's BIN."
- p: 0.40  # anchor env-tooling 0.35; raised because stages 01-11 never ran the root build task, only per-module compile/test/copyOSGiJars, and _JAVA_OPTIONS=-Xmx1200m applies to the daemon too (observed in this session's java -version output)
- resolves: at stage 12 review, from the REPORT's Deploy gate section (wall time, failing task) and the Deviations/BLOCKED sections
- if-true: coordinator fix commit on stage-12: the acceptance script accepts `--overlay-from <main BIN>` and copies that BIN to a temp dir, replacing `plugins/org.freeplane.plugin.clojure` AND `plugins/org.freeplane.plugin.script` with the worktree's `copyOSGiJars` output (the main BIN predates stage 11's ScriptClassLoader API); or raise the daemon heap for the build via GRADLE_OPTS in the preamble. Stage 13 unaffected.
- if-false: continue to stage 13 (Babashka client, private extensions) with the worktree BIN as the acceptance target from now on.

## fc-12-b
- outcome: 0
- evidence: result.json `restricted`: `(+ 1 2) yields "3"` ok=true; `(slurp "/etc/hosts") is denied` ok=true.
- category: hidden-coupling
- observation: "With the two loaders in place, the `restricted` scenario still fails before or at `(+ 1 2)`: result.json shows the trivial eval denied (an AccessControlException from a RuntimePermission such as createClassLoader, getClassLoader, setContextClassLoader or accessDeclaredMembers hit from a frame whose domain is the session DynamicClassLoader), while `file-read` passes, i.e. the restricted set is too small for Clojure to compile and run anything under an installed SecurityManager."
- p: 0.30  # anchor hidden-coupling 0.16; raised because the restricted ScriptingSecurityManager grants no RuntimePermission at all (ScriptingSecurityManager.java:45-62) and Clojure's compiler/reflector paths under a real SecurityManager have never been exercised by this plugin (the enforcement test has never run)
- resolves: at stage 12 review, from result.json (`restricted` scenario checks) and the AccessControlException stack the report quotes
- if-true: D-001b names the minimum RuntimePermissions session code always gets; since ScriptingSecurityManager cannot express that, stage 13 becomes a small freeplane_plugin_script change (a baseline grant on ScriptClassLoader or in ScriptingPolicy) with a test, and the Babashka client slips to stage 14. The charter's appetite (3 days) is probably exceeded; re-plan rather than push.
- if-false: continue; the restricted REPL is usable as is and the Babashka client stage is next.

## fc-12-c
- outcome: 0
- evidence: freeplane.log: `Clojure nREPL server on 127.0.0.1:53878` (restricted) and `:53881 with CIDER middleware` (file-read); coordinator rerun 23/23.
- category: env-tooling
- observation: "The plugin bundle does not activate or cannot require nREPL inside the OSGi app: both scenarios end with no port file, and freeplane.log shows `Clojure nREPL server failed at namespace ...` (or no Clojure line at all while the app is up), because resources in Bundle-ClassPath lib jars are not reachable through the DynamicClassLoader chain or the bundle's Import-Package/Private-Package leaves something unresolved."
- p: 0.35  # anchor env-tooling 0.35; the plugin has never been observed loading in the app (A3.1 preflight still open), stage 11's Deviation 8 could not show bundle resolution, and the deployed manifest's Private-Package lists only freeplane and freeplane.script
- resolves: at stage 12 review, from result.json (both scenarios failing at the port-file check) and the `failed at <step>` log line
- if-true: stage 13 becomes bundle packaging (manifest/bnd instructions, possibly moving nrepl/cider out of lib into the plugin jar or adding bootdelegation-visible packages) with the acceptance script as its gate; the REPL milestone grows by one stage.
- if-false: continue; the in-app loader topology is observed and recorded, closing the A3.1 preflight item.

## fc-12-d
- outcome: 0
- evidence: result.json: `port file appears within 120 s` ok=true in both scenarios; REPORT: "no dialogs appeared", TERM sufficed.
- category: spec-gap
- observation: "The acceptance's model of a fresh profile is wrong in a way that blocks it without any plugin fault: a modal on first start (update check, macOS firewall prompt for the unsigned sdkman java listening on a socket, a missing-map dialog) or the server start being tied to a map/mode-controller event that never fires headless, so the port file never appears although the app runs; the executor has to add an init script (-R), a property, or a different wait, and discloses it as a deviation."
- p: 0.20  # anchor spec-gap 0.30; lowered because the JFX spike started the same BIN with a fresh -U profile on this Mac today and reached its probe with no interaction, and the bind is loopback-only (no firewall prompt expected); not lower because the server start path through IModeControllerExtensionProvider has never been exercised in the app
- resolves: at stage 12 review, from the REPORT's Acceptance and Deviations sections (what had to change for the port file to appear)
- if-true: coordinator folds the discovered precondition into the acceptance script and `docs/stages/README.md` (acceptance practice); no new stage.
- if-false: continue.

## Unmodeled pivots (coverage sweep, 2026-12-04)

- pv-12-a hidden-coupling, overlooked: CIDER's def-wrapper defers each middleware's require to first use (cider/nrepl.clj), so under the forced session loader CIDER code would compile restricted; section 6 (eager require under the server loader) added mid-stage. The jar was open during scouting and this was not read.
- pv-12-b hidden-coupling, overlooked: `nrepl.server` loads once per test JVM under the first service's server loader, so T2's per-service identity check cannot hold in one JVM; test redesigned (Deviation 2).
- pv-12-c spec-gap, overlooked: the existing middleware test `wrap-permissions-refreshes-only-for-eval-and-load-file` conflicts with the new nil-loader refusal; `use-fixtures` added (Deviation 3).
- pv-12-d spec-gap, overlooked: an idle `interrupt` answers `session-idle` and never respawns the thread; T4 needs a long-running eval first (Deviation 4).
- pv-12-e other, external: Durant re-signed the branch with `rebase --exec`, which copied clojure-plugin's a83c121b9a onto stage-12; the merge needed `rebase --onto` (duplicate dropped, tree verified identical) instead of a fast-forward.
- Coverage this stage: 1 forecast hit against 5 unmodeled pivots. Brier: a (0.40→1) 0.36, b (0.30→0) 0.09, c (0.35→0) 0.1225, d (0.20→0) 0.04; mean 0.153.
