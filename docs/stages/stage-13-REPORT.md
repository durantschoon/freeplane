# Stage 13 report: the build says ZPlane (window title, splash, About), credits Freeplane and FreeMind, keeps its profile

Branch `stage-13`, base `03b51f7e4b` (clojure-plugin, carries the prompt). Executor: Claude Opus 5.5 on minius (host
`mac`), JDK 21.0.9 (`~/.sdkman/candidates/java/current`, Oracle GraalVM 21.0.9+7.1), Python 3.12.0, Gradle 9.1.0 wrapper.

## Checklist

- [x] Host is mac (minius); Needs probes: `java -version | grep -q '"21'` exit 0; `test -x ./gradlew && test -f
      gradle/wrapper/gradle-wrapper.jar` exit 0.
- [x] Baseline gates measured on unmodified `03b51f7e4b` before any change.
- [x] Item 1: every reader of the name listed and dispositioned (table below); profile and lock unchanged, shown.
- [x] Item 2: window title `map - ZPlane - Mind map mode <path>`, captured.
- [x] Item 3: ZPlane splash, 804x210 like the stock one, made with the JDK only from `~/.cache/zpdev/zplane-512.png`;
      captured as the running app paints it.
- [x] Item 4: About starts with the two ZPlane lines, then everything the stock About shows; captured.
- [x] Item 5: `ZPLANE.md`; a "Modified by Durant Schoon, 2026-12-19: ..." line in the header comment of each changed
      existing source file (4 Java files, `freeplane.properties`).
- [x] Item 6: backlog of remaining "Freeplane" strings below.
- [x] `build -x test` exit 0; Tests gate counts unchanged against the base; acceptance passes.

## Files changed

| File | Why |
|---|---|
| `freeplane/src/main/java/org/freeplane/view/swing/map/MapViewController.java` | forms the window title (`setFrameTitle`): the `mode_title` text has "Freeplane" replaced by the `ApplicationName` property |
| `freeplane/src/main/java/org/freeplane/main/application/FreeplaneGUIStarter.java` | creates the main `JFrame`; its initial title (before any map/mode title) is now `ApplicationName` instead of the literal "Freeplane" |
| `freeplane/src/main/java/org/freeplane/main/application/FreeplaneSplashModern.java` | splash: loads `/images/ZPlane_splash.png`; version text colour white -> ink `#211e1a` (white is invisible on paper) |
| `freeplane/src/main/java/org/freeplane/features/help/AboutAction.java` | About: two lines prepended, nothing removed |
| `freeplane/src/viewer/resources/freeplane.properties` | `ApplicationName=ZPlane` (item 1 shows it is display only) plus a one-line modification notice at the top |
| `freeplane/src/editor/resources/images/ZPlane_splash.png` (new) | the splash image, same directory as `Freeplane_splash.png`, which is kept untouched |
| `ZPLANE.md` (new) | GPL v2 §2(a) notice of changes |
| `docs/stages/stage-13-REPORT.md` | this report |

## Item 1: who reads the name

Found with `git grep` over the whole tree (Java, properties, XML, Gradle, shell, Clojure) for `ApplicationName`,
`"Freeplane"`, `"freeplane"`, `.freeplane`, `XDG_CONFIG_HOME`, `single_instance`, `Xdock:name`,
`apple.awt.application.name`, `CFBundleName`, `awtAppClassName`, `CURRENT_VERSION_DIR`.

| Reader | What it carries | Disposition |
|---|---|---|
| `freeplane.properties` `ApplicationName` | no Java, Groovy, Clojure, XML, Gradle or shell reader anywhere in the tree before this stage (`git grep -n ApplicationName` hits only the properties file, the prompt, and JOrtho's unrelated `SpellChecker.applicationName` static, which nothing sets: `setApplicationName` has no caller) | **changes** to `ZPlane`: display only. New readers (this stage): `MapViewController.setFrameTitle`, `FreeplaneGUIStarter` frame constructor, both with default `"Freeplane"` |
| `mode_title` text key (`Resources_*.properties`, "Freeplane - {0}") | the product name in the frame title | **changes at display time** via the `ApplicationName` substitution in `MapViewController`; translation files untouched |
| `new JFrame("Freeplane")` in `FreeplaneGUIStarter` | initial frame title | **changes** (display) |
| `Compat.getApplicationUserDirectory()` = `-Dorg.freeplane.userfpdir` + `CURRENT_VERSION_DIR` (`/1.12.x`); launcher sets userfpdir to `${XDG_CONFIG_HOME:-$HOME/.config}/freeplane`; default `~/.freeplane` | profile directory | **stays**: does not read `ApplicationName`; shown below as `<XDG_CONFIG_HOME>/freeplane/1.12.x` |
| `SingleInstanceManager`: `new File(Compat.getApplicationUserDirectory(), "single_instance.lock")` | single-instance lock + port | **stays** (derived from the user dir only); shown written below |
| `LogUtils` logger `org.freeplane`, log files under `<userdir>/logs` | log names | **stays** |
| `FreeplaneVersion`, `freeplane_version` resources, `.mm` header `<map version="freeplane 1.x">`, `MapVersionInterpreter` (`"Freeplane"` app name for map dialects) | file identity | **stays** |
| `UrlManager.FREEPLANE_SCHEME = "freeplane"` | URL scheme | **stays** |
| OSGi bundle ids `org.freeplane.*`, plugin ids | plugin identity | **stays** |
| `FreeplaneGUIStarter.fixX11AppName` sets `awtAppClassName = "Freeplane"` (only on Java 1.x, X11) | X11 window class (WM_CLASS, `.desktop` matching) | **stays**: identity for desktop integration |
| `-Xdock:name=Freeplane` in `freeplane_framework/script/freeplane.sh` (twice, lines 156/212 of the built `BIN/freeplane.sh`), `mac.dist.gradle:77`, Eclipse launch files under `freeplane_debughelper/` | macOS menu-bar / Dock app name | **stays in this stage**: display, but the launcher script is outside the allow-list; Durant's `ZPlane.app` launcher (dot_files) is the place it would be set. Listed in the backlog |
| `apple.awt.application.name`, `CFBundleName` | not set anywhere in the tree | n/a |
| `JOptionPane` titles `"Freeplane"` (UITools, ExportWithXSLT, MFileManager, ...) | dialog titles | **stays** (item 6), backlog |

Conclusion: renaming the display name moves no on-disk identity; nothing had to be kept on the old value by a special
path.

## Captures

Saved to `~/Repos/AGENTS/freeplane-stage-13-captures/` (also, for this session, under the scratchpad `s13/captures/`):

- `splash-painted-by-app.png`: a `FreeplaneSplashModern` created inside the running ZPlane (over nREPL) and painted into an
  image: the committed PNG plus the version `1.13.4` the app draws top right in ink.
- `main-window-robot.png`: `java.awt.Robot` capture of the main window including the native title bar, reading
  `map - ZPlane - Mind map mode /private/tmp/claude-502/.../scratchpad/s13/map.mm`. `main-window-content.png`: the frame's
  root pane painted.
- `about-robot.png`: Robot capture of the About dialog; `about-content.png`: its root pane painted.
- `results.json`: title, About texts, user dir, profile listing; `freeplane.log`; the generator
  `MakeZPlaneSplash.java`, the driver `drive.py` and `capture.clj`.

Frame title (`(.getTitle frame)` on the EDT):
```
map - ZPlane - Mind map mode /private/tmp/claude-502/-Users-durant-Repos-enveloped-efreeplane-customizations/d21ed5ec-bff2-4411-a215-e8e092e94d18/scratchpad/s13/map.mm
```
(Stock would read `map - Freeplane - Mind map mode ...`; the map name in the title is the root/view name `map`.)

About dialog texts, in order (title "About"):
```
ZPlane, a modified version of Freeplane
Based on Freeplane 1.13.4 by Dimitry Polivaev and the Freeplane team (freeplane.org), itself derived from FreeMind. Licensed under the GNU GPL v2 or later; modified by Durant Schoon, 2026, source: github.com/durantschoon/freeplane (branch zplane).
[link] Freeplane - free mind mapping and knowledge building software 1.13.4
[link] Copyright © 2000-2026 Freeplane team and others
03b51f7e4bed45aeb05acef05f90745df1e2c59d Durant Schoon 2026-12-20T02:12:39Z
Java version: 21.0.9
Installation resources: /Users/durant/Repos/others/freeplane/.claude/worktrees/stage-13/BIN/resources
[link] License: GPL 2 or later
This program is free software; ... (GPL text, unchanged)
OK
```

Profile of the launch (`XDG_CONFIG_HOME=<scratchpad>/s13/xdg`): `Compat.getApplicationUserDirectory()` in the app returned
```
/private/tmp/claude-502/-Users-durant-Repos-enveloped-efreeplane-customizations/d21ed5ec-bff2-4411-a215-e8e092e94d18/scratchpad/s13/xdg/freeplane/1.12.x
```
Its listing while running: `accelerator.properties addons ai-assistant-profiles.json auto.properties compiledscripts
formats.xml icons lib logs nrepl-port resources scanner.xml scripts secrets.properties single_instance.lock templates`
(`single_instance.lock` present: true).

Launch details: `${=G} --stop` first (`1 Daemon stopped`); one Freeplane, `BIN/freeplane.sh <scratchpad>/s13/map.mm`, own
process group, nREPL on port 0 (enabled only in the throwaway `auto.properties`), stopped with SIGTERM to that group;
`pgrep -f stage-13/BIN` empty afterwards. `screencapture` is denied in this session ("could not create image from rect"),
so captures were taken from inside the app (Robot works there).

## Splash image

`freeplane/src/editor/resources/images/ZPlane_splash.png`, 804x210 RGB (the stock `Freeplane_splash.png` is 804x210),
sha256 `ca358652570fac492519ce37d7664d5bea7968409da3cf13ed5d03e6fce2f6ef`. Made with the JDK only
(`java -Djava.awt.headless=true MakeZPlaneSplash.java ~/.cache/zpdev/zplane-512.png <out>`): paper `#f6f1e7` ground, 4 px ink
`#211e1a` border, the ZPlane mark (the 512 px icon scaled to 170 px) at left, "ZPlane" in Georgia Bold 104 in ink, a 7 px
ink rule under it, "based on Freeplane" in Georgia Italic 22. The version line is not baked in: the splash draws the
running version at runtime, top right, as it does today (now in ink). The generator source is in the captures directory.

## Gates

Preamble: `J=~/.sdkman/candidates/java/current; export JAVA_HOME=$J PATH=$J/bin:$PATH;
G="./gradlew --max-workers=2 -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"`.

| Gate | Baseline (`03b51f7e4b`, unmodified) | Final (working tree) |
|---|---|---|
| `${=G} build -x test` | `BUILD SUCCESSFUL in 29s`, 124 actionable tasks: 110 executed, 14 up-to-date; exit 0 | `BUILD SUCCESSFUL in 12s`, 124 actionable tasks: 84 executed, 40 up-to-date; exit 0 |
| Tests: `${=G} :freeplane_plugin_clojure:cleanTest :freeplane_plugin_script:cleanTest :freeplane_plugin_clojure:test :freeplane_plugin_script:test` | `BUILD SUCCESSFUL in 12s`, exit 0 | `BUILD SUCCESSFUL in 13s`, exit 0 |
| Clojure plugin XML total | 92 tests, 0 failures, 0 errors, 1 skipped | 92 tests, 0 failures, 0 errors, 1 skipped |
| Clojure runner line | `test-main: 3; fences-test: 13; script-test: 14; freeplane.repl-test: 4; freeplane.repl.middleware-test: 7` (41) | identical (41), 0 failures, 0 errors |
| Script plugin XML total | 104, 0 failures | 104, 0 failures |
| Java 8 API (added Java lines grepped for `readString|List.of|Set.of|Map.of|var |isBlank|.strip(|.repeat(|writeString`) | n/a | no hits |
| Acceptance `python3 freeplane_plugin_clojure/acceptance/nrepl_in_app.py --bin BIN --out build/acceptance` | not run (see Deviation 2) | exit 0; `"passed": true`; restricted 11/11 checks, file-read 12/12 checks; `Clojure nREPL server on 127.0.0.1:64936` and `... 127.0.0.1:64946 with CIDER middleware` |

Both build logs carry the same 13 pre-existing javadoc `error: malformed HTML` lines in `freeplane_api/.../BorderRO.java`
(javadoc warnings-as-output; the build still succeeds); identical count before and after.

Acceptance was run with `TMPDIR=<scratchpad>/s13/acc-tmp` and `XDG_CONFIG_HOME=<scratchpad>/s13/acc-xdg`, so its `-U`
profiles were `<scratchpad>/s13/acc-tmp/freeplane-nrepl-restricted-45v_nudo` and `.../freeplane-nrepl-file-read-2q6ilkq5`
(deleted by the script because everything passed). `result.json` copied to the captures directory as
`acceptance-result.json`.

`git diff 03b51f7e4b --stat` (index at commit time, this report included):
```
 ZPLANE.md                                          |  30 +++
 docs/stages/stage-13-REPORT.md                     | 221 +++++++++++++++++++++
 .../src/editor/resources/images/ZPlane_splash.png  | Bin 0 -> 17837 bytes
 .../org/freeplane/features/help/AboutAction.java   |   8 +
 .../main/application/FreeplaneGUIStarter.java      |   8 +-
 .../main/application/FreeplaneSplashModern.java    |   7 +-
 .../view/swing/map/MapViewController.java          |   6 +-
 .../src/viewer/resources/freeplane.properties      |   3 +-
 8 files changed, 277 insertions(+), 6 deletions(-)
```

## Decisions

1. Title via substitution, not translations: `MapViewController` replaces "Freeplane" in the `mode_title` text with the
   `ApplicationName` property. This changes the title in every locale whose `mode_title` spells "Freeplane" in Latin
   letters, without touching 38 translation files or `Resources_en.properties` (which `check_translation` polices and
   which plugin stages edit). Korean (`프리플레인`) and Hindi transliterations keep their own spelling.
2. `ApplicationName` is the single display knob (it had no reader at all). Defaults of `"Freeplane"` in both new
   readers keep upstream behaviour if the property is absent.
3. New `ZPlane_splash.png` beside the untouched `Freeplane_splash.png`, and the constant points at it, rather than
   overwriting the stock binary: a later upstream change to the stock image cannot conflict.
4. The About strings are English literals in `AboutAction` (Durant's exact wording), not translation keys, for the same
   reason as 1; the long credit line is an HTML label with a 460 px body width so the dialog does not grow to one
   ~1100 px line.
5. Version on the splash stays runtime-drawn (correct for every build), recoloured to ink because the new ground is paper.
6. The constant name `FREEPLANE_SPLASH_PNG` is kept (rename would be churn in an upstream file).

## Deviations

1. Splash capture is the app painting a fresh `FreeplaneSplashModern` into an image over nREPL, not a screenshot of
   the startup splash: macOS denies `screencapture` to this session, and the startup splash is gone before any in-app
   hook can run. The title and About captures are real on-screen pixels (`java.awt.Robot` inside the app).
2. Acceptance was not run on the unmodified base (only `build -x test` and the Tests gate were); it was run once on
   the final tree and passed.
3. The prompt says "stage 12 counts unchanged"; the README records 81 (1 skipped) for stage 12, but the base
   `03b51f7e4b` measures 92 (1 skipped): commits `9a08617673` and `b48866c332` after stage 12 added
   `BundleLoadRedirectTest` and other tests. I held final to the measured base (92/1 skipped, runner 41, script 104),
   which is unchanged.
4. `freeplane.properties` had no header comment; the modification notice went in as a new first-line `#` comment.
5. `FreeplaneGUIStarter.java` was changed (initial `JFrame` title) though the prompt named it only to read around the
   splash; it forms the window title before the first mode title is set, so I counted it among "the files that form
   the title".
6. Importing the acceptance module from my capture driver created `freeplane_plugin_clojure/acceptance/__pycache__/`;
   I deleted it before committing.
7. The version shown everywhere is `1.13.4` (the fork's build version), and the About's revision line shows the base
   commit; the prompt's examples did not fix a version.

## Backlog: remaining user-visible "Freeplane" strings (seen, not changed)

- `freeplane/src/viewer/resources/translations/Resources_en.properties`: 49 lines, among them `about_text` (About's
  third line, kept by instruction), `copyright`, `QuitAction.text` ("Quit Freeplane"), `OpenFreeplaneSiteAction.text`,
  `FreeplaneHandbook.text`, `FreeplaneHelpStarter.tooltip`, `OpenApiDocumentationAction.text`, `WhatsNewAction.text`,
  `dialect_info.warning`, `addons.installer.too.new/too.old`, `really_convert_to_current_version`,
  `OptionPanel.convert_to_current_version`, `OptionPanel.keepSelectedNodeVisible`, many `OptionPanel.*.tooltip`,
  `org.freeplane.plugin.bugreport.*`, `plugins/ScriptEditor.FORBIDDEN_ACTION`, `ScriptEditor.tooltip`,
  `xslt_export_not_possible`, `Freeplane.progress.*` (key names only), and the same in 37 other `Resources_*.properties`.
- Java `JOptionPane` titles `"Freeplane"`: `core/ui/components/UITools.java` (lines 197, 202, 203, 269, 477),
  `features/encrypt/SwingPasswordStrategy.java:38`, `features/export/mindmapmode/ExportWithXSLT.java:230,260`,
  `features/export/mindmapmode/XmlImporter.java:53`, `features/map/mindmapmode/clipboard/MMapClipboardController.java:149`,
  `features/mode/mindmapmode/SaveAcceleratorPresetsAction.java:68`,
  `features/presentations/mindmapmode/PresentationPngExporter.java:108`, `features/text/mindmapmode/MTextController.java:477`,
  `features/url/UrlManager.java:228`, `features/url/mindmapmode/ExportBranchAction.java:109`,
  `features/url/mindmapmode/MFileManager.java:447,816`, `main/application/LastOpenedList.java:373`.
- `main/mindmapmode/UpdateCheckAction.java:348` (`new JLabel("Freeplane")` in the update dialog).
- macOS menu-bar/Dock name: `-Xdock:name=Freeplane` in `freeplane_framework/script/freeplane.sh` (156, 212),
  `mac.dist.gradle:77`; Dock icon `freeplane256.png`.
- Help/handbook maps, the What's New map, the stock `Freeplane_splash.png` (now unused), installer and portableApps
  resources.

## Merge notes (clojure-plugin -> zplane)

None of the files this stage touches has a commit on `clojure-plugin` since `350a4a726d`; plugin stages live in
`freeplane_plugin_clojure/`, `Resources_en.properties` and Gradle files, which this stage does not touch. Friction can
come only from upstream merges into `clojure-plugin` that edit `MapViewController.setFrameTitle`,
`FreeplaneGUIStarter`'s frame creation, `FreeplaneSplashModern` or `AboutAction.actionPerformed`, or the first lines of
`freeplane.properties`. `ZPLANE.md` and `ZPlane_splash.png` are new files.

## Open questions

1. Should the macOS menu-bar name (`-Xdock:name`) become ZPlane? It needs the launcher script (outside this allow-list)
   or the `ZPlane.app` wrapper in dot_files.
2. Dialog title of About stays "About"; "About ZPlane" would need a text key or a literal.
3. `ZPLANE.md` says the source is the `zplane` branch on GitHub; the branch is not pushed yet, so the GPL source offer
   holds only once it is.
