# Stage 14 report: ZPlane 0.1.0-alpha has its own version, the splash's version reads with dots, the Mac menu bar says ZPlane

Branch `stage-14`, base `37ece7f346` (`zplane`, carries stage 13 and the prompt). Executor: Claude Opus 5.5 on minius
(host `mac`, macOS 27.2.1), JDK 21.0.9 (`~/.sdkman/candidates/java/current`, Oracle GraalVM 21.0.9+7.1), Gradle 9.1.0
wrapper, Python 3.12.0 (fontTools 4.59.0 for the font diagnosis).

## Checklist

- [x] Host is mac (minius). Needs probes: `java -version 2>&1 | grep -q '"21'` exit 0; `test -x ./gradlew && test -f
      gradle/wrapper/gradle-wrapper.jar` exit 0.
- [x] Baseline gates measured on unmodified `37ece7f346` before any change.
- [x] Item 1: `zplane_version=0.1.0-alpha` in `freeplane.properties`; shown on the splash (top right and the small
      line), About's first line, and the startup log. `freeplane_version`, `FreeplaneVersion`, file formats, update
      check, profile unchanged.
- [x] Item 2: comma diagnosis (below); version drawn in Georgia, reads with dots; captured.
- [x] Item 3: `-Xdock:name=ZPlane` and `-Dapple.awt.application.name=ZPlane` in `freeplane_framework/script/freeplane.sh`;
      `mac.dist.gradle` untouched. Menu bar could not be captured; JVM arguments from `ps` below.
- [x] Item 4: `ZPLANE.md` has the version scheme and this stage's changes, dated.
- [x] `build -x test` exit 0; Tests gate counts equal to stage 13's; acceptance passes; one launch with captures;
      profile `<XDG_CONFIG_HOME>/freeplane/1.12.x`.

## Files changed

| File | Why |
|---|---|
| `freeplane/src/viewer/resources/freeplane.properties` | new key `zplane_version=0.1.0-alpha` (next to `ApplicationName`) and a modification notice line |
| `freeplane/src/main/java/org/freeplane/main/application/FreeplaneSplashModern.java` | top right "ZPlane <zplane_version>"; small line "based on Freeplane <version>"; both in Georgia |
| `freeplane/src/main/java/org/freeplane/features/help/AboutAction.java` | first line "ZPlane <zplane_version>, a modified version of Freeplane" |
| `freeplane/src/main/java/org/freeplane/main/application/ApplicationResourceController.java` | the startup log line's file (`showSysInfo`, called from `FreeplaneGUIStarter.createController` and `FreeplaneHeadlessStarter`): one extra line `zplane_version = ...` |
| `freeplane_framework/script/freeplane.sh` | `-Xdock:name=ZPlane` (both places) and `-Dapple.awt.application.name=ZPlane`; a modification notice after the shebang |
| `ZPLANE.md` | version scheme, this stage's changes |
| `docs/stages/stage-14-REPORT.md` | this report |

No new resource and no font file.

## Item 1: where the version lives, and why

`zplane_version=0.1.0-alpha` in `freeplane/src/viewer/resources/freeplane.properties`, on the line after
`ApplicationName=ZPlane`. Why there and not a new resource: all three readers (splash, About, `showSysInfo`) already run
after the `ResourceController` is set up and already use it, so `getProperty("zplane_version")` needs no new loading
code (a new `zplane_version.properties` would need `FileUtils.loadProperties` repeated in three places, or a new helper
class outside the allow-list); and it sits beside the other ZPlane display knob, `ApplicationName`, so the ZPlane
identity is one file. `version.properties` (Freeplane's version, read by `build.gradle`) is not touched. Caveat in Open
questions 1.

Shown:
- Splash: "ZPlane 0.1.0-alpha" top right (where "1.13.4" was), "based on Freeplane 1.13.4" in the small line.
- About, first line: `ZPlane 0.1.0-alpha, a modified version of Freeplane` (the second line still reads "Based on
  Freeplane 1.13.4 by ...").
- Startup log (`<profile>/logs/log.0` and stdout):
  ```
  INFO: freeplane_version = 1.13.4; freeplane_xml_version = freeplane 1.12.15
  zplane_version = 0.1.0-alpha
  git revision = 37ece7f34684f0d9efd2401226090958bd1df3f1 Durant Schoon 2026-12-20T03:05:42Z
  ```

## Item 2: the comma diagnosis

Not a missing glyph, not a locale format. Something else: the glyph is tiny at 20 px.

- Locale: the string comes from `FreeplaneVersion.numberToString()`, which appends the char `'.'` between ints; no
  `NumberFormat`, no locale anywhere on the path.
- Font: `fonts/gentium-subset.ttf` (Gentium Basic Regular, 2048 units/em) maps U+002E to glyph `period`, a single
  closed round contour, bbox x 131..369, y -40..236 (`fontTools`); it has no `comma` glyph at all, so nothing can
  substitute one. Rendered at 160 px it is a round dot (`gentium-probe.png`).
- At the splash's 20 px the period is 2.3 x 2.7 px and reaches 0.4 px below the baseline. Grayscale antialiasing
  (with or without the font's TrueType hinting: the hinted `drawString` and an unhinted outline fill look the same,
  `gentium-20px-hinted-vs-outline-zoom.png`) turns it into a 1-2 px vertical smear that hangs below the baseline next
  to the digits' serifs, which reads as a comma. At 2x (a Retina backing store) the same text reads as dots
  (`stock-version-zoom.png`, middle row). So the commas show at 1x, as in stage 13's capture.
- Stock splash from the base: the pre-stage-13 paint code (`Freeplane_splash.png`, white Gentium 20 at
  `width - w - 48, 28`, text antialiasing on) reproduced in `StockSplash.java` shows the same "1,13,4" at 1x
  (`stock-splash-reproduced-1x.png`, `stock-version-zoom.png` top row). It was always there in white; it became
  noticeable on the paper background.

Fix: the version is drawn in Georgia (the font the committed `ZPlane_splash.png` was made with: "ZPlane" in Georgia
Bold, "based on Freeplane" in Georgia Italic), 20 px plain, ink, same position. Georgia's period is a clear dot at 20 px
(`stock-version-zoom.png` bottom row, `splash-version-zoom.png`). This was also forced by item 1: the Gentium subset only
has digits, space, `.` and the letters `a b e h l p t`, so it cannot draw "ZPlane" or "-" (`canDisplayUpTo("ZPlane
0.1.0-alpha")` = 0). No font file was added; Georgia ships with macOS (on a system without it, Java falls back to its
Dialog font, which has every glyph).

"based on Freeplane 1.13.4": the words "based on Freeplane" are baked into `ZPlane_splash.png` (not in the allow-list),
so `paint` covers that line with a paper rectangle (x 218..788, y 158..200, clear of the rule at y 146..153 and the
border) and redraws the whole line in Georgia Italic 22 at the generator's position (222, 184) with the version
appended. The result is pixel-for-pixel the same text as the image's line on macOS plus the version.

## Item 3: menu-bar name

`freeplane_framework/script/freeplane.sh`: `xdockname='-Xdock:name=ZPlane'` (line 157) and
`JAVA_OPTS="-Xdock:name=ZPlane -Dapple.awt.application.name=ZPlane $JAVA_OPTS"` (line 213). `apple.awt.application.name`
was added too because on recent JDKs/macOS the menu-bar name of a non-bundled process is taken from it when set; I could
not verify which of the two macOS 27 uses (no screenshot), so both are set. `mac.dist.gradle` (the stock `.app` bundle,
`-Xdock:name=Freeplane` at line 77, `CFBundleName`) is unchanged on purpose: it builds the stock bundle, and Durant's
`ZPlane.app` launcher in dot_files runs `BIN/freeplane.sh`.

Menu-bar capture: a `java.awt.Robot` capture of the screen's top strip (0,0 700x40) from inside the app, after
`toFront` and `Desktop.requestForeground`, came back a uniform dark gray (`menu-bar-robot-blank.png`, extrema
45/45/50): the menu bar is not captured from this session, and `screencapture` is denied as in stage 13. Instead, the
launched JVM (from `ps -ww -o pid,command -g <pgid>`):
```
10723 /Users/durant/.sdkman/candidates/java/current/bin/java -XX:MaxRAM=20g -XX:MaxRAMPercentage=15.0 -Dorg.freeplane.userfpdir=/private/tmp/claude-502/-Users-durant-Repos-enveloped-efreeplane-customizations/d21ed5ec-bff2-4411-a215-e8e092e94d18/scratchpad/s14/xdg/freeplane -Dorg.freeplane.old_userfpdir=/Users/durant/.freeplane -Dorg.freeplane.globalresourcedir=/Users/durant/Repos/others/freeplane/.claude/worktrees/stage-14/BIN/resources -Dswing.systemlaf=javax.swing.plaf.metal.MetalLookAndFeel -Xdock:name=ZPlane -Dapple.awt.application.name=ZPlane -Xdock:icon=/Users/durant/Repos/others/freeplane/.claude/worktrees/stage-14/BIN/freeplane256.png -Djava.security.manager=allow -Dorg.osgi.framework.system.capabilities=osgi.ee;osgi.ee="JavaSE";version:List="1.8,15" --add-opens java.desktop/com.apple.eawt.event=ALL-UNNAMED --add-opens java.desktop/com.apple.eawt=ALL-UNNAMED --add-opens java.desktop/javax.swing.text.html=ALL-UNNAMED --add-opens java.desktop/sun.awt.X11=ALL-UNNAMED --add-exports java.desktop/sun.awt.shell=ALL-UNNAMED --add-exports java.desktop/sun.swing=ALL-UNNAMED --add-exports java.desktop/sun.awt=ALL-UNNAMED -XX:+IgnoreUnrecognizedVMOptions -Xdock:name=ZPlane -jar /Users/durant/Repos/others/freeplane/.claude/worktrees/stage-14/BIN/freeplanelauncher.jar /private/tmp/claude-502/-Users-durant-Repos-enveloped-efreeplane-customizations/d21ed5ec-bff2-4411-a215-e8e092e94d18/scratchpad/s14/map.mm
```
and in the app `(System/getProperty "apple.awt.application.name")` => `"ZPlane"`.

## Captures

`~/Repos/AGENTS/freeplane-stage-14-captures/`:

- `splash-painted-by-app.png` (sha256 `66952bcf6baa1be87d4eb61062d9ee93b20992d1fcba3bed4248f0a08cc9aaaa`): a
  `FreeplaneSplashModern` created inside the running ZPlane over nREPL and painted into an image, as stage 13 did;
  `splash-painted-by-app-2x.png` the same at scale 2; `splash-version-zoom.png` both text lines magnified.
- `about-robot.png` (on-screen pixels via `java.awt.Robot`), `about-content.png` (root pane painted).
- `main-window-robot.png`, `main-window-content.png`: title `map - ZPlane - Mind map mode <scratchpad>/s14/map.mm`.
- `menu-bar-robot-blank.png`: the failed menu-bar capture (see item 3).
- Diagnosis: `stock-splash-reproduced-1x.png`, `stock-splash-reproduced-2x.png`, `stock-version-zoom.png` (rows: stock
  Gentium 1x, stock Gentium 2x, Georgia 1x), `gentium-probe.png`, `gentium-20px-hinted-vs-outline-zoom.png`, and the
  programs `StockSplash.java`, `FontProbe.java`.
- `results.json` (title, About texts, `zplane_version` and `apple.awt.application.name` read in the app, user dir,
  profile listing, `ps`), `freeplane.log` (stdout of the launch), `drive.py` and `capture.clj` (the driver),
  `acceptance-result.json`.

About texts in order (title "About"): `ZPlane 0.1.0-alpha, a modified version of Freeplane`; `Based on Freeplane 1.13.4
by Dimitry Polivaev and the Freeplane team (freeplane.org), itself derived from FreeMind. Licensed under the GNU GPL v2 or
later; modified by Durant Schoon, 2026, source: github.com/durantschoon/freeplane (branch zplane).`; `[link] Freeplane -
free mind mapping and knowledge building software 1.13.4`; `[link] Copyright © 2000-2026 Freeplane team and others`;
`37ece7f34684f0d9efd2401226090958bd1df3f1 Durant Schoon 2026-12-20T03:05:42Z`; `Java version: 21.0.9`; `Installation
resources: .../stage-14/BIN/resources`; `[link] License: GPL 2 or later`; the GPL text; `OK`.

Profile of the launch (`XDG_CONFIG_HOME=<scratchpad>/s14/xdg`): `Compat.getApplicationUserDirectory()` returned
```
/private/tmp/claude-502/-Users-durant-Repos-enveloped-efreeplane-customizations/d21ed5ec-bff2-4411-a215-e8e092e94d18/scratchpad/s14/xdg/freeplane/1.12.x
```
listing while running: `accelerator.properties addons ai-assistant-profiles.json auto.properties compiledscripts
formats.xml icons lib logs nrepl-port resources scanner.xml scripts secrets.properties single_instance.lock templates`.

Launch details: one Freeplane, `BIN/freeplane.sh <scratchpad>/s14/map.mm` in its own process group, nREPL on port 0
(enabled only in the throwaway `auto.properties`), stopped with SIGTERM to that group; `pgrep -f stage-14/BIN` empty
afterwards. Durant's ZPlane (PID 351, port 7888) was not touched. No `--stop`: every Gradle call used `--no-daemon`
(another session's daemon, PID 51960, was running).

## Gates

Preamble: `J=~/.sdkman/candidates/java/current; export JAVA_HOME=$J PATH=$J/bin:$PATH;
G="./gradlew --no-daemon --max-workers=2 -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"`.

| Gate | Baseline (`37ece7f346`, unmodified) | Final (working tree) |
|---|---|---|
| `${=G} build -x test` | `BUILD SUCCESSFUL in 26s`, `124 actionable tasks: 110 executed, 14 up-to-date`; exit 0 | `BUILD SUCCESSFUL in 17s`, `124 actionable tasks: 84 executed, 40 up-to-date`; exit 0 |
| Tests: `${=G} :freeplane_plugin_clojure:cleanTest :freeplane_plugin_script:cleanTest :freeplane_plugin_clojure:test :freeplane_plugin_script:test` | `BUILD SUCCESSFUL in 16s`, `36 actionable tasks: 16 executed, 20 up-to-date`; exit 0 | `BUILD SUCCESSFUL in 19s`, `36 actionable tasks: 16 executed, 20 up-to-date`; exit 0 |
| Clojure plugin XML total | 92 tests, 0 failures, 0 errors, 1 skipped | 92 tests, 0 failures, 0 errors, 1 skipped |
| Clojure runner line | `test-main: 3 tests, 0 failures, 0 errors; freeplane.script.fences-test: 13 tests, 0 failures, 0 errors; freeplane.script-test: 14 tests, 0 failures, 0 errors; freeplane.repl-test: 4 tests, 0 failures, 0 errors; freeplane.repl.middleware-test: 7 tests, 0 failures, 0 errors;` | identical |
| Script plugin XML total | 104 tests, 0 failures, 0 errors, 0 skipped | 104 tests, 0 failures, 0 errors, 0 skipped |
| Java 8 API (added Java lines grepped for `readString\|List.of\|Set.of\|Map.of\|var \|isBlank\|.strip(\|.repeat(\|writeString`) | n/a | no hits (grep exit 1) |
| Acceptance `python3 freeplane_plugin_clojure/acceptance/nrepl_in_app.py --bin BIN --out build/acceptance` | not run (as stage 13, Deviation 2) | exit 0; `"passed": true` (top level and both scenarios); restricted and file-read checks all `ok`; `Clojure nREPL server on 127.0.0.1:53086` and `... 127.0.0.1:53096 with CIDER middleware` |

Both build logs carry the same 13 pre-existing javadoc `error: malformed HTML` lines (`freeplane_api/.../BorderRO.java`);
the build succeeds; count identical before and after. Acceptance ran with `TMPDIR=<scratchpad>/s14/acc-tmp`,
`XDG_CONFIG_HOME=<scratchpad>/s14/acc-xdg` and `PYTHONDONTWRITEBYTECODE=1` (no `__pycache__` left in the tree).

`git diff 37ece7f346 --stat` (index at commit time, this report included): see the end of this report.

## Decisions

1. `zplane_version` in `freeplane.properties` (reasons under item 1).
2. Georgia for both splash text lines, by family name, no bundled font: it is the font the splash image's own words
   use, has a clear period at 20 px and every glyph needed. Size 20 kept for the version, position kept.
3. The small line is repainted whole (paper rectangle, then the full text) rather than appending " 1.13.4" after the
   baked words: appending needs the runtime font's advance to match the generator's exactly, which fails wherever
   Georgia is missing; repainting stays aligned everywhere.
4. Splash text still drawn only when the splash image comes from the same place as the class (the existing guard), so
   a user-supplied splash image gets no ZPlane text, as before.
5. The `zplane_version` line in the startup log is a second line inside the same `LogUtils.info` block, right after
   `freeplane_version`, so it is one extra line, not a second log record.
6. Both `-Xdock:name` and `-Dapple.awt.application.name` set (item 3).

## Deviations

1. The stock splash was not captured from a running base build; it was reproduced by `StockSplash.java` with the
   pre-stage-13 paint code (same image, font file, size, colour, position, antialiasing hint) into a `BufferedImage`,
   the same Java2D path the in-app capture uses. Building and launching the pre-stage-13 base would have needed a
   second worktree and a second Freeplane.
2. The menu bar was not captured (blank Robot capture; `screencapture` denied); JVM arguments reported instead, as the
   prompt allows.
3. `-Dapple.awt.application.name=ZPlane` added only on the `JAVA_OPTS` line; the `xdockname` variable (line 157) only
   carries `-Xdock:name`. The final command has both (shown above); `-Xdock:name=ZPlane` appears twice, as
   `-Xdock:name=Freeplane` did.
4. `freeplane.sh` had no header comment; the modification notice went in as a `#` line right after the shebang.
5. `freeplane.properties` got a second "Modified by" line under stage 13's instead of extending it; same for the Java
   headers (a second "Modified by" sentence under stage 13's).
6. The unused `gentium-subset.ttf` and `gentium-license.txt` stay in `freeplane/src/editor/resources/fonts/` (nothing
   else reads them now; deleting is outside the allow-list).
7. Gradle ran with `--no-daemon` on every call instead of `--stop` first, because another session's daemon was alive.
8. `ZPLANE.md`'s "Unchanged on purpose" line said "version numbers"; it now says "Freeplane's version number", since
   ZPlane now has its own.

## Merge notes (clojure-plugin -> zplane)

New overlap with plugin work: `freeplane_framework/script/freeplane.sh` (two lines plus the notice) and
`ApplicationResourceController.showSysInfo` (two lines). Neither has commits on `clojure-plugin` since `350a4a726d`;
friction comes only from upstream edits to the `Xdock`/`JAVA_OPTS` block of the launcher or to `showSysInfo`.

## Open questions

1. `zplane_version` is a property default, so a user's `auto.properties` could override it (Freeplane only writes keys
   that differ from the defaults and the key is in no preferences panel, so this happens only by hand). If that should be
   impossible, it would move to its own resource read with `FileUtils.loadProperties`.
2. Georgia draws old-style figures: "0.1.0" shows a short round zero that can read as a lowercase "o" at 20 px
   (`splash-version-zoom.png`). A lining-figure serif (for example "Times New Roman") would avoid that at the cost of
   matching the image's words less.
3. The bug-report plugin (`ReportGenerator.java:145`) also writes `freeplane_version = ...`; it does not carry
   `zplane_version` (outside the allow-list).
4. The splash image still bakes "based on Freeplane" without a version; regenerating `ZPlane_splash.png` without that
   line would make the runtime repaint (Decision 3) unnecessary.
5. Whether macOS 27 takes the menu-bar name from `-Xdock:name` or `apple.awt.application.name` is unverified; Durant can
   check by eye on the next `BIN/freeplane.sh` start.
6. The coordinator tags `zplane-v0.1.0-alpha` after the merge (prompt); `ZPLANE.md` names the tag.

## Diff stat

`git diff 37ece7f346 --stat` (index at commit time, this report included):

```
 ZPLANE.md                                          |  22 +-
 docs/stages/stage-14-REPORT.md                     | 232 +++++++++++++++++++++
 .../org/freeplane/features/help/AboutAction.java   |   4 +-
 .../application/ApplicationResourceController.java |   4 +
 .../main/application/FreeplaneSplashModern.java    |  39 ++--
 .../src/viewer/resources/freeplane.properties      |   2 +
 freeplane_framework/script/freeplane.sh            |   5 +-
 7 files changed, 284 insertions(+), 24 deletions(-)
```
