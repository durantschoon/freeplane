# Stage 16 report: a test-only option keeps Freeplane's main window from ever being shown

Branch `stage-16`, base `a2604726b4` (`zplane`, carries the stage 16 prompt). Executor: Claude Opus 5.5 on minius
(host `mac`), JDK 21 (`~/.sdkman/candidates/java/current`), Gradle wrapper, `--no-daemon --max-workers=2`.

**Launch gate:** not cleared for the first commit (nothing launched while coding, building and testing). The
coordinator then cleared exactly one trial ("go" from Durant); it ran once, 2026-12-21 12:32:29-12:32:41, and this
report was amended with its results. No other Freeplane or Java GUI was started.

## Checklist

- [x] Host mac (`hostname` = `minius`). Needs probes (as stages 13-15):
      `~/.sdkman/candidates/java/current/bin/java -version 2>&1 | grep -q '"21'` exit 0;
      `test -x ./gradlew && test -f gradle/wrapper/gradle-wrapper.jar` exit 0.
- [x] Baseline gates on unmodified `a2604726b4` before any change.
- [x] `org.freeplane.test.hiddenframe`, read once at startup (`UITools.MAIN_FRAME_HIDDEN`, a static final read
      from `System.getProperties()` when `UITools` loads; exact match `"true"`, like `org.freeplane.nosplash`).
- [x] Under it: the main frame is made displayable and laid out but never shown; no splash.
- [x] Every show/raise site of the main frame found and guarded or shown inert (table below).
- [x] Without the property: unchanged in effect (how checked: below).
- [x] Unit test `UIToolsHiddenFrameTest` (7 tests) for the decision.
- [x] `ZPLANE.md`: the option and why.
- [x] Trial (`bb looks-acceptance` with the property): exit 0, PASSED, `focus kept: Ghostty`. Durant's own
      observation of the screen: pending.

## How it works

1. `FreeplaneGUIStarter` (frame creation): under the property the main frame is a `NeverShownFrame`, a private
   `JFrame` subclass whose only change is `isShowing()` returning `isDisplayable()`, and a
   `NeverShownFrameRepaintManager` is installed with `RepaintManager.setCurrentManager`. Without the property the
   frame is created by the original expression, unchanged.
2. `FreeplaneGUIStarter` (splash): `splash.setVisible(true)` is skipped under the property, as under `nosplash`.
   The splash object is still constructed (as with `nosplash`), never shown, and disposed in `showFrame`.
3. `FreeplaneGUIStarter.showFrame`: under the property `frame.addNotify(); frame.validate(); return;` in place of
   `frame.setVisible(true)` and the extended-state restore. `contentPane.setVisible(true)` and the rest of
   `finishStartup` run as before.
4. `UITools.showFrame` (the re-show on opening a recent map, `LastOpenedList` line 363, and in
   `FileRevisionsDialog`): the `setVisible(true); toFront()` is skipped when the root is the hidden main frame
   (`UITools.isHiddenMainFrame`: property on, a `Window` named `mainFreeplaneFrame`). Hiding a visible splash
   there is unchanged.
5. `MapViewDockingWindows.afterViewChange` (map-view switch): the de-iconify `setExtendedState(... & ~ICONIFIED)`
   is skipped for the hidden main frame. `dockedView.restore()/restoreFocus()` stay; their focus requests are
   refused by AWT (item "focus" below).

### The displayable-without-showing method, and why it needs two more pieces

Measured from the JDK 21 sources (`lib/src.zip`), not by a launch (the gate):

- **`addNotify()` + `validate()` vs `pack()`**: chose `addNotify()` + `validate()`. `pack()` would also create the
  peer and lay out, but resizes the frame to its preferred size, replacing the stored bounds
  (`getStoredFrameBounds`) the map viewport sizes come from. `Window.addNotify` creates the `LWWindowPeer`, whose
  initialisation calls `setVisible(target.isVisible())` = `false` (`LWComponentPeer.java:324`), so the NSWindow is
  created but never ordered in.
- **One `validate()` is not enough.** Maps are loaded after `showFrame`, and every later change revalidates through
  `RepaintManager.addInvalidComponent`, which takes `SwingUtilities.getValidateRoot(c, true)`; that returns null
  when any ancestor up to the window is not `isVisible()` (`SwingUtilities.java:2252`), and the never-shown frame
  is not. So without help, nothing loaded after startup would ever be laid out. `NeverShownFrameRepaintManager`
  calls `super` (unchanged behaviour for every other window, including JavaFX delegates), and for a component
  inside the never-shown frame finds the validate root exactly as the JDK does, except that the frame itself
  counts as visible, and validates the collected roots in one `invokeLater`, as the JDK's processing runnable does.
- **`isShowing()`.** Code in the fork and in freeplane-customizations waits for a *showing* map view:
  `MapViewChangeObserverCompound.mapViewCreated` fires `afterViewDisplayed` only once `createdMapView.isShowing()`
  (listeners: `MapController.select` after opening, `LastOpenedList` selection restore, `MFileManager` drop
  target); the edge-ornament overlay (`edge_ornaments/app.clj` `sync-overlay!` and `paint-ornaments!`) attaches and
  paints only while the viewport / map view `isShowing()`; the looks acceptance paints that overlay. `Window.isShowing()`
  is `return visible` (`Window.java:2800`) and a child's `isShowing()` asks its parent's, so overriding it on the
  frame alone makes every component in it report showing, without touching the `visible` field that the peer
  and AWT use. `isVisible()` is deliberately **not** overridden: the peer copies it at creation
  (`LWComponentPeer.java:324`) and `LWWindowPeer.focusAllowedFor` reads it (`:1331`), so a `true` there would
  show or focus the window.

### Every show/raise site of the main frame

| Site | What it does | Under the property |
|---|---|---|
| `FreeplaneGUIStarter.java` splash, `splash.setVisible(true)` | shows the splash | skipped |
| `FreeplaneGUIStarter.showFrame`, `frame.setVisible(true)` + `setExtendedState` | shows the frame | replaced by `addNotify()` + `validate()` |
| `UITools.showFrame` (from `LastOpenedList.java:363`, `FileRevisionsDialog.java:258`) | `setVisible(true); toFront()` | skipped for the main frame |
| `MapViewDockingWindows.afterViewChange:564` | de-iconify on map-view switch | skipped for the main frame |
| `ApplicationViewController.java:359-363` | ICONIFIED → NORMAL, `setExtendedState` at init | left: runs before the peer exists (`Frame.setExtendedState` only stores the state when `peer == null`, `Frame.java:759`), and on macOS `CPlatformWindow.setWindowState` returns at once for a peer that is not visible (`:999`) |
| `FindAction.java:141` `windowAncestor.toFront()` (the find bar's window = main frame) | raise | left: `Window.toFront_NoClientCode` does nothing unless `visible` (`Window.java:1315`), which stays false |
| Focus: `focusMapViewLater` (`MapViewDockingWindows:786`), `MapView:2976`, `FrameController.transferFocusFrom`, docking `restoreFocus()` | request focus inside the frame | left: `Component.requestFocusHelper` refuses when the heavyweight (the frame) is not `isVisible()` (`Component.java:7965`), before any peer call; `focusMapViewLater` then adds a window-focus listener that never fires and runs `onFocus` after its 5 retries, as for an unfocused shown frame |
| `UITools.getValidFrameBounds` clamp (`UITools` 285-313) | moves bounds onto a screen | left: bounds of a window never shown |
| `FrameController.setFullScreen` (mac: `Compat.setFullScreenOnMac` → `MacChanges`; non-mac: `dispose()` + `showWindows` of the windows that were visible) | full screen | **not guarded**: tests of the looks do not toggle it; on mac it asks AppKit to toggle full screen on the NSWindow, which would likely order it in. Open question 2 |
| `EditorHolder.activate`, `CommandSearchAction`, `IconSelectionPlugin`, `TagCategoryEditor`, `NodeList`, `FormulaEditor`, script plugin dialogs | raise their own dialogs | out of scope (dialogs) |

Dialogs that would still show under the property if something opened them (out of scope; the looks run opens
none): any `JOptionPane` message (errors, "map changed on disk", save prompts at quit), Preferences, About, the
node editor dialog, the find/replace and node-list dialogs, the update check and survey dialogs, the add-on
installer, `FileRevisionsDialog` itself.

### Without the property: unchanged in effect, how checked

Every new branch is behind `UITools.MAIN_FRAME_HIDDEN` (false unless the property is exactly `"true"`) or
`isHiddenMainFrame` (which returns false at once when it is false): the frame is created by the original
expression, the splash condition is the original one `&& true`, `showFrame` reaches the original lines, and the two
added `&& !isHiddenMainFrame(...)` conditions are `&& true`. No `RepaintManager` is installed. The only new
unconditional code is loading `UITools`' two static fields (a `System.getProperties()` read). Checked by reading the
diff (above) and by the unit test `noComponentIsTheHiddenMainFrame_withoutTheProperty`; the Tests gate's counts are
unchanged.

## Files changed

| File | Change |
|---|---|
| `freeplane/src/main/java/org/freeplane/main/application/FreeplaneGUIStarter.java` | `NeverShownFrame`, `NeverShownFrameRepaintManager`, `createNeverShownFrame`; frame creation, splash start and `showFrame` under the property; modification notice |
| `freeplane/src/main/java/org/freeplane/core/ui/components/UITools.java` | `HIDDEN_FRAME_PROPERTY`, `MAIN_FRAME_HIDDEN`, `hidesMainFrame(Properties)`, `isHiddenMainFrame(Component)`; guard in `showFrame`; modification notice |
| `freeplane/src/main/java/org/freeplane/main/application/MapViewDockingWindows.java` | guard on the de-iconify in `afterViewChange`; modification notice |
| `freeplane/src/test/java/org/freeplane/core/ui/components/UIToolsHiddenFrameTest.java` | new, 7 tests (next to `FrameResynchronizerTest`) |
| `ZPLANE.md` | 2026-12-21 entry |
| `docs/stages/stage-16-REPORT.md` | this report |

## Gates

Preamble: `J=~/.sdkman/candidates/java/current; export JAVA_HOME=$J PATH=$J/bin:$PATH;
G="./gradlew --no-daemon --max-workers=2 -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"`.

| Gate | Baseline (`a2604726b4`, unmodified) | Final (working tree) |
|---|---|---|
| `${=G} build -x test` | `BUILD SUCCESSFUL in 27s`, `124 actionable tasks: 110 executed, 14 up-to-date`; exit 0 | `BUILD SUCCESSFUL in 15s`, `124 actionable tasks: 93 executed, 31 up-to-date`; exit 0 |
| Tests: `${=G} :freeplane_plugin_clojure:cleanTest :freeplane_plugin_script:cleanTest :freeplane_plugin_clojure:test :freeplane_plugin_script:test` | `BUILD SUCCESSFUL in 28s`, `36 actionable tasks: 16 executed, 20 up-to-date`; exit 0 | `BUILD SUCCESSFUL in 15s`, `36 actionable tasks: 16 executed, 20 up-to-date`; exit 0 |
| Clojure plugin XML total | 92 tests, 0 failures, 0 errors, 1 skipped | 92 tests, 0 failures, 0 errors, 1 skipped |
| Clojure runner line | `test-main: 3 tests, 0 failures, 0 errors; freeplane.script.fences-test: 13 tests, 0 failures, 0 errors; freeplane.script-test: 14 tests, 0 failures, 0 errors; freeplane.repl-test: 4 tests, 0 failures, 0 errors; freeplane.repl.middleware-test: 7 tests, 0 failures, 0 errors;` | identical |
| Script plugin XML total | 104 tests, 0 failures, 0 errors, 0 skipped | 104 tests, 0 failures, 0 errors, 0 skipped |
| New unit test: `${=G} :freeplane:test --tests 'org.freeplane.core.ui.components.UIToolsHiddenFrameTest'` | n/a | `BUILD SUCCESSFUL in 9s`; XML `UIToolsHiddenFrameTest 7 tests, 0 failures, 0 errors, 0 skipped` |
| Java 8 API (added lines grepped for `readString\|List\.of\|Set\.of\|Map\.of\|var \|isBlank\|\.strip\(\|\.repeat\(\|writeString`) | n/a | no hits (grep exit 1); lambdas, method references, `LinkedHashSet`, `RepaintManager.setCurrentManager`, `Window.isShowing` are Java 8 or older |

Counts read from the test-result XML after `cleanTest`. Both build logs carry the same 13 pre-existing javadoc
`error: malformed HTML` lines. The built `BIN/core/org.freeplane.core/lib/freeplaneeditor-1.13.4.jar` contains
`FreeplaneGUIStarter$NeverShownFrame`.

`git diff a2604726b4 --stat` (index at amend time):
```
 ZPLANE.md                                          |  10 +
 docs/stages/stage-16-REPORT.md                     | 253 +++++++++++++++++++++
 .../org/freeplane/core/ui/components/UITools.java  |  19 +-
 .../main/application/FreeplaneGUIStarter.java      |  86 ++++++-
 .../main/application/MapViewDockingWindows.java    |   5 +-
 .../core/ui/components/UIToolsHiddenFrameTest.java |  54 +++++
 6 files changed, 423 insertions(+), 4 deletions(-)
```

## Trial

Cleared by the coordinator after the first commit; run exactly once, against this worktree's `BIN` as built for the
gates above (not rebuilt; the Tests gate's `cleanBUILD` tasks had left `BIN` intact). "main" was messaged right
before the launch. One Freeplane JVM, five sample copies; 12:32:29 to 12:32:41.

Command (from the freeplane-customizations checkout, `main` at `4631843`):

```
FREEPLANE_BIN=<worktree>/BIN FREEPLANE_ROOT=<worktree> XDG_CONFIG_HOME=<scratchpad>/s16/xdg \
JDK_JAVA_OPTIONS='-Dorg.freeplane.test.hiddenframe=true' bb looks-acceptance
```

Results:

- **Exit code 0**; `result: .../freeplane-customizations/build/acceptance/looks_result.edn PASSED`.
- **Picked up:** line 1 of `build/acceptance/looks_freeplane.log` is
  `NOTE: Picked up JDK_JAVA_OPTIONS: -Dorg.freeplane.test.hiddenframe=true`.
- **Focus line:** `ok   focus kept: Ghostty : {:before "Ghostty", :samples 101, :fronts ["Ghostty"], :ready true, :background true}`.
- **Painting without a shown frame:** every looks check passed, including the four that attach and paint the
  edge-ornament overlay offscreen (broadsheet, graphite x2, and pebble's "paints no pixel" step; the overlay
  reports `:visible true`, layer 100, bounds `[774 70 753 717]`, and the painted images carry the expected colours).
- **Every ok / FAIL / step line** (payloads cut; 0 FAIL):

```
  - bb looks writes the five copies into the temporary directory
  - port file appears within 120 s
  - the five copies are open
ok   broadsheet: loaded, the seven zplane.* styles, the question styled zplane.question, attributes hidden (view type hide)
ok   broadsheet: defaultstyle.selection carries BACKGROUND_COLOR #efe8da as the template gives it
ok   console: loaded, the seven zplane.* styles, the question styled zplane.question, attributes hidden (view type hide)
ok   console: defaultstyle.selection carries BACKGROUND_COLOR #0b6e77 as the template gives it
ok   graphite: loaded, the seven zplane.* styles, the question styled zplane.question, attributes hidden (view type hide)
ok   graphite: defaultstyle.selection carries BACKGROUND_COLOR #111111 as the template gives it
ok   lamplight: loaded, the seven zplane.* styles, the question styled zplane.question, attributes hidden (view type hide)
ok   lamplight: defaultstyle.selection carries BACKGROUND_COLOR #ebe5f3 as the template gives it
ok   pebble: loaded, the seven zplane.* styles, the question styled zplane.question, attributes hidden (view type hide)
ok   pebble: defaultstyle.selection carries BACKGROUND_COLOR #c3cfda as the template gives it
ok   the templates' faces are all fonts Java lists: Avenir Next, Charter, Gill Sans, Helvetica Neue, Menlo
ok   broadsheet: the edge-ornament overlay is in the layered pane over the map, visible and non-interactive; logic gives no per-edge shape; under the template's 6 px underline the answer's and the que
ok   graphite: the edge-ornament overlay is in the layered pane over the map, visible and non-interactive; logic gives a highlight for the question's first edge, and the painted overlay has #FAFAFA wh
ok   graphite: node-outline gives the question node a polygon of 5 to 7 vertices around its main view, and the painted overlay has #8A8A8A on at least one of its sides
  - pebble: the edge-ornament overlay is there, non-interactive, and logic gives no shape for the question's first edge and no outline for the question node; the overlay paints no pixel
ok   focus kept: Ghostty
  - the log has no CompilerException, XML parse or template error, and no Edge ornaments: not loaded
```

- `terminating Freeplane: {:signalled 2, :killed 0}`: the harness stopped its JVM itself; no PID of mine was left
  (`pgrep -fl freeplanelauncher` empty afterwards).
- The Freeplane log has no exception and no SEVERE line; its one warning is the product's own
  `Percentage bars: not loaded (java.lang.ClassNotFoundException: javafx.animation.AnimationTimer); run bb jfx-install`,
  an environment matter of the product side, unrelated to this stage.
- **Was any window of the JVM on screen?** Not measured through the nREPL, by my mistake: the sampler I ran beside
  the harness (one read-only eval a second of `java.awt.Window/getWindows` with `isVisible`/`isShowing`) looked
  for the port file under `$TMPDIR` (`/tmp`), but the harness's profile was under Java's temp dir
  (`/var/folders/.../T/freeplane-looks-acceptance-...`); with no match, its `ls -t` listed the working directory and
  all 11 attempts read a port file named `logs` and failed (`port file logs is missing or unreadable`). It never
  connected, so it sent nothing to the JVM. Indirect evidence: no splash and no `setVisible(true)` on the main frame
  is reachable under the property (code above); the focus watcher's 101 samples over the whole run saw only Ghostty
  in front; the log shows nothing. **Durant's own observation: pending** (the coordinator relays it).

**How the trial passes the property (harness read, not edited).** `acceptance_harness.clj` `start-freeplane!`
sets the child's `JAVA_OPTS` itself, from `test-java-opts`: `-Dorg.freeplane.nosplash=true`, then
`-Dapple.awt.UIElement=true -Dzplane.test.background=true` (unless `ZPLANE_TEST_FOREGROUND=1`), then the caller's
`:extra-java-opts`; it does **not** read the environment's `JAVA_OPTS`, and `looks_acceptance.clj` passes only
`-Dllm.edit.state.dir=...`. So `JAVA_OPTS` in the environment cannot carry the property for this acceptance. The
environment itself is inherited (`process/process` with `:extra-env` merges into the parent's), and `freeplane.sh`
starts `"${JAVACMD}"` (`$JAVA_HOME/bin/java`, JDK 21), whose launcher reads `JDK_JAVA_OPTIONS`. The planned command:

```
cd <freeplane-customizations> && \
FREEPLANE_BIN=<worktree>/BIN FREEPLANE_ROOT=<worktree> XDG_CONFIG_HOME=<scratchpad>/s16/xdg \
JDK_JAVA_OPTIONS='-Dorg.freeplane.test.hiddenframe=true' bb looks-acceptance
```

`-Dapple.awt.UIElement=true` already comes from the harness. The launcher prints
`NOTE: Picked up JDK_JAVA_OPTIONS: -Dorg.freeplane.test.hiddenframe=true` into the Freeplane log, which shows the
property reached the JVM; `freeplane.sh`'s own `java -version` probe also picks it up, harmlessly.

## Deviations

1. **`isShowing()` is overridden on the never-shown frame** and **a repaint manager is installed** under the
   property. The prompt named only "`addNotify()` plus `validate()`, or `pack()`"; from the JDK sources neither
   keeps a window laid out after startup or lets "showing"-gated code (the fork's `afterViewDisplayed`, the product's
   edge-ornament overlay) run, so the looks could not pass. Both are inert without the property. The decision rests
   on source reading; the trial is the measurement.
2. The decision lives in `UITools` (constant + pure `hidesMainFrame(Properties)`), not in `FreeplaneGUIStarter`,
   because `UITools` and `MapViewDockingWindows` read it too and `UITools` is the shared lower layer. The property
   is read once when `UITools` loads (early in startup), not at the point of use as `nosplash` is.
3. Exact match `"true"` (case-sensitive), as `nosplash`; `TRUE` or `yes` do not hide the frame (pinned by a test).
4. `ApplicationViewController` (the ICONIFIED → NORMAL at init) and `FindAction` (`toFront`) are not edited: shown
   inert above from the JDK sources. `FrameController` full screen is not guarded (Open question 2).
5. The splash object is still constructed under the property (as under `nosplash`), never shown.
6. No launch before the gate was cleared, and no standalone Swing probe (a headless JVM cannot create a `JFrame`; a
   non-headless one is a Java GUI the gate forbade). The one cleared trial is the measurement.
7. The window-state sampler I ran beside the trial never connected (wrong temp directory, see Trial), so the
   frame's `isVisible`/`isShowing` were not read from the live JVM. I did not launch again to retry (one launch
   was cleared). The stat line of the first commit (194 for this report) is replaced by the amend-time stat.

## Open questions

1. The harness cannot pass extra JVM options to `looks-acceptance` through `JAVA_OPTS`; `JDK_JAVA_OPTIONS` works
   around it for the trial. For regular use the product side would add the property to `background-java-opts`
   (or honour the environment's `JAVA_OPTS`); not done here (another repo).
2. Full screen (`FrameController.setFullScreen`) under the property: on macOS it asks AppKit to toggle full screen
   on the NSWindow, which would likely order it in; on other systems it disposes the frame's peer. The
   `percentage_bars_full_screen` acceptance would hit it if it ever ran with the property.
3. Under the property any dialog parented to the main frame still shows (list above); a test that opens one would
   take focus again.
4. Wallpaper-style checks that measure *dirty regions* will see none: Swing's dirty-region bookkeeping still skips
   the never-shown frame (only revalidation is handled). The looks run paints offscreen and is not affected.
