# Stage 16: a test-only option keeps Freeplane's main window from ever being shown

Host: mac (minius). Same preamble and rules as stage 15 (JDK 21, `--max-workers=2`, `--no-daemon`, build only in your
worktree, `git -c commit.gpgsign=false commit`, never push, never `--no-verify`). **Launch gate**: no Freeplane launch
until the coordinator's message clears it (Durant's test windows take his keyboard); do everything else first, then
stop and report what launches remain.
Needs: as stage 15.

**Branch.** Your worktree is on `stage-16`, based on `zplane` at the SHA in the launch message; the coordinator merges
it into `zplane`. Upstreaming is not a goal, but keep it small and self-contained.

## Motivation (measured, freeplane-customizations stage 34, 2026-12-21)

Durant runs macOS Stage Manager; every acceptance's test Freeplane opened a window, took focus and stole his keyboard.
With `-Dapple.awt.UIElement=true` focus is kept at launch, but: Freeplane clamps the stored main-window bounds onto a
screen (`UITools.getValidFrameBounds`, lines 285-313) and turns ICONIFIED into NORMAL at startup
(`ApplicationViewController` 359-363), so a window shows for about 3 s in a screen corner; macOS clamps a programmatic
move off-screen back into a visible sliver; an iconified frame is restored on every map-view switch (the window
re-show in `UITools`, around lines 780-792: `window.setVisible(true); window.toFront()`), and while it was iconified
macOS made Finder the front app, so his keyboard went there. Durant chose a fork option ("go with 3").

## The change

1. A system property, `org.freeplane.test.hiddenframe` (like `org.freeplane.nosplash`, read once at startup): when
   `true`, the main frame is made displayable (peer created, laid out, so map views and overlays paint, e.g. by
   `frame.addNotify()` plus `validate()`, or `pack()` without showing; measure which works) but never shown:
   `FreeplaneGUIStarter.showFrame` skips `frame.setVisible(true)`, and every other place that shows or raises the
   main frame (find them all: the `UITools` re-show, `toFront`, `requestFocus` on the frame, de-iconify) does nothing
   for it under the property. Dialogs that the tests do not open are out of scope; list any that would still show.
   Without the property, behaviour is byte-for-byte unchanged in effect (say how you checked).
2. Under the property also skip the splash entirely (as `nosplash`), so nothing appears at all.
3. Tests where the fork's test setup allows (a unit test that the decision reads the property); the main proof is the
   live trial.
4. `ZPLANE.md`: the option and why.

## Trial (needs the gate)

With clearance: build, then run freeplane-customizations' `bb looks-acceptance` against your worktree's BIN with
`FREEPLANE_BIN=<your worktree>/BIN`, `FREEPLANE_ROOT=<your worktree>`, your own `XDG_CONFIG_HOME` under your scratchpad,
and `JAVA_OPTS` carrying `-Dorg.freeplane.test.hiddenframe=true -Dapple.awt.UIElement=true` (check how that harness
passes extra JVM options; do not edit freeplane-customizations: if it cannot pass them, say so and the coordinator
handles the product side). Record: whether every looks check still passes (painting without a shown frame), the focus
line, and whether any window of the JVM is ever on screen (the coordinator relays Durant's own observation). Message
"main" right before the launch.

## Allowed files

The files that show or raise the main frame (name each), the splash start in `FreeplaneGUIStarter.java`, a test file
if the fork's test setup has a natural home for it, `ZPLANE.md`, `docs/stages/stage-16-REPORT.md`.

## Definition of Done

`${=G} build -x test` exits 0; the Tests gate passes with stage 15's counts; the trial as above (or the report says
it was not cleared); Java 8 API; `git status --short` clean; `git show --stat` only allowed files.

## Commit

Message exactly: `ZPlane: org.freeplane.test.hiddenframe keeps the main window unshown for test runs`

## Report

`docs/stages/stage-16-REPORT.md` in the commit: base, gates, every show/raise site found and how it is guarded, the
displayable-without-showing method measured, the trial's results, Deviations, Open questions.

## Blocked protocol

As stage 13. If map views cannot paint without a shown frame, stop and report with measurements rather than showing
the frame.
