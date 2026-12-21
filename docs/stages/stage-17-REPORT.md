# Stage 17 report: ZPlane's splash puts its top edge on the screen's vertical centre

Branch `stage-17`, base `e57631d9ef` (`zplane`, carries stage 16 and the stage 17 prompt). Executor: Claude Opus 5.5
on minius (host `mac`), JDK 21 (`~/.sdkman/candidates/java/current`), Gradle wrapper, `--no-daemon --max-workers=2`.
No Freeplane and no window launched.

## Checklist

- [x] Host mac (`hostname` = `minius`). Needs (as stage 15, by reference to 13):
      `~/.sdkman/candidates/java/current/bin/java -version 2>&1 | grep -q '"21'` exit 0;
      `test -x ./gradlew && test -f gradle/wrapper/gradle-wrapper.jar` exit 0.
- [x] Baseline gates on unmodified `e57631d9ef` before any change.
- [x] `FreeplaneSplashModern` constructor: x unchanged (centred); y = `screenSize.height / 2` (integer division),
      clamped with `Math.min(..., screenSize.height - labelSize.height)` so the bottom stays on the screen.
- [x] Modification notice in the file's header comment; `ZPLANE.md` 2026-12-21 entry.
- [x] No other change.

## The change

```java
final int topOnVerticalCentre = screenSize.height / 2;
final int topKeepingBottomOnScreen = screenSize.height - labelSize.height;
setLocation(screenSize.width / 2 - (labelSize.width / 2), Math.min(topOnVerticalCentre, topKeepingBottomOnScreen));
```

**Does the clamp ever engage on 1512x982?** No. The splash image (`images/ZPlane_splash.png`) is 804 x 210
(`file` output). y = 982 / 2 = 491; 491 + 210 = 701 < 982, so `Math.min(491, 772)` = 491. The clamp engages only
when the lower half of the screen is shorter than the splash, i.e. a screen height below 420 px. x on that screen:
1512 / 2 - 804 / 2 = 756 - 402 = 354 (unchanged from before). `getScreenSize()` is the primary screen's full logical
size including the menu bar, as before.

## Gates

Preamble: `J=~/.sdkman/candidates/java/current; export JAVA_HOME=$J PATH=$J/bin:$PATH;
G="./gradlew --no-daemon --max-workers=2 -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"`.

| Gate | Baseline (`e57631d9ef`, unmodified) | Final (working tree) |
|---|---|---|
| `${=G} build -x test` | `BUILD SUCCESSFUL in 24s`, `124 actionable tasks: 110 executed, 14 up-to-date`; exit 0 | `BUILD SUCCESSFUL in 14s`, `124 actionable tasks: 83 executed, 41 up-to-date`; exit 0 |
| Tests: `${=G} :freeplane_plugin_clojure:cleanTest :freeplane_plugin_script:cleanTest :freeplane_plugin_clojure:test :freeplane_plugin_script:test` | `BUILD SUCCESSFUL in 17s`, `36 actionable tasks: 16 executed, 20 up-to-date`; exit 0 | `BUILD SUCCESSFUL in 17s`, `36 actionable tasks: 16 executed, 20 up-to-date`; exit 0 |
| Clojure plugin XML total | 92 tests, 0 failures, 0 errors, 1 skipped | 92 tests, 0 failures, 0 errors, 1 skipped |
| Clojure runner line | `test-main: 3 tests, 0 failures, 0 errors; freeplane.script.fences-test: 13 tests, 0 failures, 0 errors; freeplane.script-test: 14 tests, 0 failures, 0 errors; freeplane.repl-test: 4 tests, 0 failures, 0 errors; freeplane.repl.middleware-test: 7 tests, 0 failures, 0 errors;` | identical |
| Script plugin XML total | 104 tests, 0 failures, 0 errors, 0 skipped | 104 tests, 0 failures, 0 errors, 0 skipped |
| Java 8 API (added lines grepped for `readString\|List\.of\|Set\.of\|Map\.of\|var \|isBlank\|\.strip\(\|\.repeat\(\|writeString`) | n/a | no hits (grep exit 1); `Math.min` and `int` locals only |

Counts read from the test-result XML after `cleanTest`; they match stage 15's (Clojure 92 with 1 skipped, script 104).

`git diff e57631d9ef --stat` (before adding this report):
```
 ZPLANE.md                                                           | 3 +++
 .../java/org/freeplane/main/application/FreeplaneSplashModern.java  | 6 +++++-
 2 files changed, 8 insertions(+), 1 deletion(-)
```

## Deviations

1. The clamp is one-sided (bottom only, as the prompt asks); a screen shorter than the splash would put its top
   above y = 0. Not reachable on any real display.
2. Two named locals instead of an inline expression, so no comment is needed in production code (guardrail 5).
3. Not checked on screen (launch gate); Durant checks it after rebuilding.

## Open questions

1. `getScreenSize()` is the primary display; on a multi-monitor setup the splash sits on the primary display's
   centre line, as before. The scripts' four-bar splash (freeplane-customizations stage 38) must use the same
   screen and the same full-height measure (not the usable area below the menu bar) for the two edges to meet.
