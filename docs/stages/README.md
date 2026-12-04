# Stages

Delegated implementation for the `clojure-plugin` branch. Roadmap: `TODO_clojure.md`.
This directory is process material: remove it from the branch before opening the upstream PR.

## Numbering

One global sequence. Each stage has `stage-NN-PROMPT.md` (committed to `clojure-plugin`
before launch; the committed text is canonical) and `stage-NN-REPORT.md` (written by the
executor, committed with the change). Each stage is one branch `stage-NN` and one commit.

## Gates

Stages 01-10 ran inside `orb-guix`, the Guix Docker container under OrbStack on the Mac, where the default
Java is a JRE and `gradle` is not on PATH. Every Gradle command there uses this preamble:

```bash
J=$(ls -d /gnu/store/*openjdk-25*-jdk | head -1)
export JAVA_HOME=$J PATH=$J/bin:$PATH
G="./gradlew -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"
```

| Gate | Command |
|---|---|
| Compile | `$G :freeplane_plugin_clojure:compileJava :freeplane_plugin_clojure:compileTestJava` |
| Tests | `$G :freeplane_plugin_clojure:test :freeplane_plugin_script:test` |
| Deploy | `$G :freeplane_plugin_clojure:copyOSGiJars` then list `BIN/plugins/org.freeplane.plugin.clojure/lib/` |
| Java 8 API | `git diff` shows no Java 9+ API or syntax (`Files.readString`, `List.of`, `var`, `String.isBlank`, ...). `-source 8` on JDK 25 does not catch these. |

Baseline (2026-11-20, `350a4a726d`): Clojure plugin 1 JUnit test (wrapping 2 `clojure.test`
tests) passing; script plugin 99/99 passing. After stages 01-02 (`6442b71fde`): Clojure plugin 16, script plugin 99. After stages 03-05 (`6ef05fc24c`): Clojure plugin 38, script plugin 99. After stages 06-10 (`fbe93cd989`): Clojure plugin 56 (+30 `clojure.test` tests in the runner), script plugin 99. After stage 11 (`98578f933c`): Clojure plugin 76 with 1 skipped (+37 `clojure.test` in the runner), script plugin 104. After stage 12 (`9857445104`): Clojure plugin 81 with 1 skipped (+41 `clojure.test` in the runner), script plugin 104; `build -x test` and the in-app acceptance (`freeplane_plugin_clojure/acceptance/`) are gates from stage 12 on.

On the Mac itself (host `mac`, stage 11 onward when a stage says so) use `J=~/.sdkman/candidates/java/current`
(JDK 21) in place of the Guix path, add `--max-workers=2`, and expect the `SecurityManager` enforcement test to skip.

If a Gradle daemon was started with another JDK, run `$G --stop` first.

`gradlew` and `gradle/wrapper/` are gitignored, so a fresh worktree has neither. Copy them in
from the main checkout (`cp gradlew <wt>/ && mkdir -p <wt>/gradle && cp -r gradle/wrapper <wt>/gradle/`).
zsh does not word-split `$G`; use `${=G}` or write the command out.

## Guardrails

Principle: **information, once obtained, is never silently discarded or degraded.**

1. **Stay in the allow-list.** A change needed outside it ⇒ STOP and ask.
2. **Follow existing Freeplane patterns** (`freeplane_plugin_script` is the reference). Inventing
   a new framework or public API ⇒ STOP and ask.
3. **Functional core, imperative shell.** Pure logic (source building, name filtering) lives in
   small package-private classes with no I/O and no Clojure runtime calls; the engine is thin wiring.
4. **Errors are explicit.** Script failures surface as `javax.script.ScriptException` carrying the
   original cause; never swallow or replace with a generic message.
5. **Java 8 compatible** production code. No comments or Javadoc in new production Java
   (self-documenting names, per the repo `CLAUDE.md`); tests may have short comments.
6. **No speculative generality.** Extract only what this stage uses.
7. **Know what you don't know.** If Clojure or Freeplane behaviour differs from what the prompt
   assumes, do not guess or weaken a test to pass ⇒ STOP and report under Blocked.
8. **Never touch** `1.12.x`, `1.13.x`, or any remote. Do not force-push.

## Coordinator practices

- Stage prompts land on `clojure-plugin` before launch.
- Agent worktrees start from the fork's default branch (`1.12.x`), not `clojure-plugin`: the launch
  message must name the base commit and tell the executor to branch from it.
- Don't make a constant package-private when Clojure test code must read it; Clojure interop
  only sees public members (stage 01 needed a follow-up commit for this).
- Report test counts only from the test-result XML after `cleanTest` (stage 03's report had a wrong count).
- Probe semantics the tests don't pin down, such as metadata on returned values: stage 03's first version
  passed every test while leaking `:line` metadata into script results.
- Before a reviewer audits a worktree, make sure no executor is still editing it.
- Retro at stage 10 (reports 05-08): most deviations came from prompt gaps. Every prompt must state behaviour
  for invalid or unknown input and the return value of each side-effecting function, or carry an
  "Unspecified behaviour you must decide and disclose" section.
- Reviewer probes beyond the enumerated tests found three real bugs (03 metadata leak, 06 unparsable throw,
  07 dropped build number). Every review prompt includes targeted REPL probes of edge semantics.
- The Clojure plugin's JUnit count hides `clojure.test` growth (one runner test). Reports give both the XML
  total and the runner's per-namespace line.
- Fix requests go back to the original executor as an extra commit (no amend), after its reviewer has finished.
- At most one in-flight stage touches any shared file (`settings.gradle`, root `build.gradle`,
  `freeplane_plugin_clojure/build.gradle`, `TODO_clojure.md`).
- Executors commit locally; the coordinator pushes and merges.
- Executors run on Sonnet; a stage that blocks or fails review twice is re-run with Fable.
- Review = fresh `stage-reviewer` mechanical pass + coordinator diff read + independent gate rerun
  on the merged union. Report-reading alone is not review.
- Anchor estimates on the conservative case; preflight risky stages early.
- Retro every 5 stages: re-read the last five REPORTs' Deviations and Open questions, update this section.
- The coordinator ticks `TODO_clojure.md` boxes after merge; executors do not edit it.
- From stage 12 the pipeline is the branching-stages variant: a sealed forecast is committed with each
  prompt (`docs/stages/forecasts/README.md`), and `forecasts/CHARTER.md` holds the goal in Durant's words.
- Executor worktrees live at `.claude/worktrees/stage-NN` (gitignored) so the MetaMap's worktree scan and
  `prob-tree` see them; the coordinator creates the worktree from the `clojure-plugin` commit that carries
  the prompt and copies `gradlew` + `gradle/wrapper/` into it before launch.
- Unattended (overnight) executors commit with `git -c commit.gpgsign=false`; Durant re-signs the branch
  before anything is pushed. The pinentry dialog an expired cache opens would otherwise hold the stage.
- Executor tier is `reasoning` per `~/.claude/agent-roles.conf` (the "Sonnet" line above is historical).
- An in-app acceptance (real Freeplane, throwaway `-U` profile, bencode client) is a gate from stage 12 on;
  a failing acceptance is reported with its `result.json`, not hidden, and is Blocked only when the app does
  not start at all.
