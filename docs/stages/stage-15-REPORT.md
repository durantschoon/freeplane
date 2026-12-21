# Stage 15 report: the About dialog's ZPlane line stands apart from the credit below it

Branch `stage-15`, base `c6130aad1e` (`zplane`, carries the stage 15 prompt). Executor: Claude Opus 5.5 on minius
(host `mac`), JDK 21 (`~/.sdkman/candidates/java/current`), Gradle wrapper. No Freeplane was launched (per the prompt);
Durant checks the dialog after rebuilding.

## Checklist

- [x] Host mac (minius, `hostname` = `minius`). Needs probes (as stages 13/14):
      `~/.sdkman/candidates/java/current/bin/java -version 2>&1 | grep -q '"21'` exit 0;
      `test -x ./gradlew && test -f gradle/wrapper/gradle-wrapper.jar` exit 0.
- [x] Baseline gates on unmodified `c6130aad1e` before any change.
- [x] One blank line of space after the ZPlane line, before the credit; no font or weight change to either line.
- [x] Modification notice line in `AboutAction.java`; this stage's line in `ZPLANE.md`'s list of changes.
- [x] `build -x test` exit 0; Tests gate with stage 14's counts; Java 8 API on added lines; status clean; only
      allowed files.
- [x] No Freeplane launch, no in-app acceptance, no capture.

## The spacing chosen

The dialog's other messages use no spacing at all: `actionPerformed` stacks every `addMessage`/`addUri` component
directly in a vertical `Box`, so there was nothing existing to reuse. Chosen: a vertical strut one text line high, as
a new private method `addBlankLine(Box)` called right after the ZPlane line. It is a `Box.Filler` (what
`Box.createVerticalStrut` returns) with min/preferred `0 x h` and max `Short.MAX_VALUE x h`, where `h` is the preferred
height of the component just added (the ZPlane line's `JTextField`), and `setAlignmentX(LEFT_ALIGNMENT)` like every
other component in the box. A strut rather than an empty message because an empty `JTextField` would be a focusable,
selectable, empty field in the dialog's tab order.

Headless Swing probe (plain JDK, Metal look and feel, no Freeplane; `<scratchpad>/s15/probe/BlankLineProbe.java`
reproduces the first three components and the layout):
```
JTextField java.awt.Rectangle[x=0,y=0,width=598,height=15]
Filler java.awt.Rectangle[x=0,y=15,width=598,height=15]
JLabel java.awt.Rectangle[x=0,y=30,width=598,height=15]
```
The blank line is exactly one text line high and the credit stays flush left. (The `JLabel` height there is for the
probe's short text; the real credit wraps.)

## Files changed

| File | Change |
|---|---|
| `freeplane/src/main/java/org/freeplane/features/help/AboutAction.java` | `addBlankLine(box)` after the ZPlane line; new `addBlankLine` method; `import java.awt.Dimension`; modification notice line dated 2026-12-21 |
| `ZPLANE.md` | 2026-12-21 entry in "Changes from Freeplane" |
| `docs/stages/stage-15-REPORT.md` | this report |

## Gates

Preamble: `J=~/.sdkman/candidates/java/current; export JAVA_HOME=$J PATH=$J/bin:$PATH;
G="./gradlew --no-daemon --max-workers=2 -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"`.

| Gate | Baseline (`c6130aad1e`, unmodified) | Final (working tree) |
|---|---|---|
| `${=G} build -x test` | `BUILD SUCCESSFUL in 29s`, `124 actionable tasks: 110 executed, 14 up-to-date`; exit 0 | `BUILD SUCCESSFUL in 15s`, `124 actionable tasks: 83 executed, 41 up-to-date`; exit 0 |
| Tests: `${=G} :freeplane_plugin_clojure:cleanTest :freeplane_plugin_script:cleanTest :freeplane_plugin_clojure:test :freeplane_plugin_script:test` | `BUILD SUCCESSFUL in 17s`, `36 actionable tasks: 16 executed, 20 up-to-date`; exit 0 | `BUILD SUCCESSFUL in 16s`, `36 actionable tasks: 16 executed, 20 up-to-date`; exit 0 |
| Clojure plugin XML total | 92 tests, 0 failures, 0 errors, 1 skipped | 92 tests, 0 failures, 0 errors, 1 skipped |
| Clojure runner line | `test-main: 3 tests, 0 failures, 0 errors; freeplane.script.fences-test: 13 tests, 0 failures, 0 errors; freeplane.script-test: 14 tests, 0 failures, 0 errors; freeplane.repl-test: 4 tests, 0 failures, 0 errors; freeplane.repl.middleware-test: 7 tests, 0 failures, 0 errors;` | identical |
| Script plugin XML total | 104 tests, 0 failures, 0 errors, 0 skipped | 104 tests, 0 failures, 0 errors, 0 skipped |
| Java 8 API (added Java lines grepped for `readString\|List\.of\|Set\.of\|Map\.of\|var \|isBlank\|\.strip\(\|\.repeat\(\|writeString`) | n/a | no hits (grep exit 1); `Box.Filler`, `Dimension`, `Short.MAX_VALUE` are Java 1.2 API |

Counts read from the test-result XML after `cleanTest`. Both build logs carry the same 13 pre-existing javadoc
`error: malformed HTML` lines; the build succeeds either way.

`git diff c6130aad1e --stat` (index at commit time):
```
 ZPLANE.md                                          |  2 +
 docs/stages/stage-15-REPORT.md                     | 84 ++++++++++++++++++++++
 .../org/freeplane/features/help/AboutAction.java   | 12 ++++
 3 files changed, 98 insertions(+)
```

## Deviations

1. The prompt offered "an empty message or a vertical strut"; I used a `Box.Filler` built directly rather than
   `Box.createVerticalStrut(h)`, only so its X alignment can be set to `LEFT_ALIGNMENT` without a cast
   (`createVerticalStrut` returns `Component`). The object is the same kind `createVerticalStrut` makes. A 0-wide
   centred filler would not have shifted anything either; LEFT just matches the other components.
2. The line height is taken from the ZPlane line's own preferred height at run time, not a constant, so it follows
   the look and feel and font scaling.
3. Not checked in the real app (no launch, by the prompt); the layout was checked with a standalone headless Swing
   probe in the scratchpad only.
4. Every Gradle call used `--no-daemon`; no daemon was stopped.

## Open questions

1. The dialog's remaining lines (homepage link, copyright link, revision, Java version, resources, licence) are still
   packed with no spacing; out of scope here.
