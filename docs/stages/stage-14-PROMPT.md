# Stage 14: ZPlane 0.1.0-alpha has its own version, the splash's version reads with dots, and the Mac menu bar says ZPlane

Host: mac (minius). Same preamble, rules and launch limits as stage 13 (`docs/stages/stage-13-PROMPT.md`: JDK 21,
`--max-workers=2`, throwaway `XDG_CONFIG_HOME` under your scratchpad only, never port 7888, one Freeplane at a time,
stop only your own java PIDs, never `pkill -f freeplane`, never touch tmux, `git -c commit.gpgsign=false commit`, never
push). Build only in your worktree; Durant's `BIN/` in the main checkout is his running build.
Needs: as stage 13.

**Branch.** Your worktree is on `stage-14`, based on `zplane` at the SHA in the launch message (it carries stage 13);
the coordinator merges it into `zplane`. Never `clojure-plugin`.

Read first: `docs/stages/stage-13-REPORT.md` (Open questions 1-2, the backlog, Deviation 7), `ZPLANE.md`,
`freeplane/src/viewer/resources/freeplane.properties`, `FreeplaneSplashModern.java` (`getVersionText`, the font
`/fonts/gentium-subset.ttf`), `AboutAction.java`, `freeplane_framework/script/freeplane.sh` and `mac.dist.gradle`
(`-Xdock:name=Freeplane`), `org/freeplane/core/util/FreeplaneVersion.java`.

## Motivation (Durant, 2026-12-19)

Asked whether ZPlane should be versioned "alpha": "yes to 0.1.0-alpha". The proposal he accepted: ZPlane carries its
own version beside Freeplane's ("ZPlane 0.1.0-alpha (based on Freeplane 1.13.4)"); the minor number rises with each
batch of features he calls done; "-alpha" becomes "-beta" when someone else could install it from written steps; the
coordinator tags `zplane-v0.1.0-alpha` on `zplane` after the merge. Stage 13 left: the splash's version drawn as
"1,13,4" (capture `~/Repos/AGENTS/freeplane-stage-13-captures/splash-painted-by-app.png`), and the macOS menu-bar
name still "Freeplane".

## The change

1. **ZPlane's version.** One source of truth, `zplane_version=0.1.0-alpha` (in `freeplane.properties` or a new
   resource; say which and why). Shown: the splash ("ZPlane 0.1.0-alpha" where the version sits today, and "based on
   Freeplane 1.13.4" in the small line), About's first line ("ZPlane 0.1.0-alpha, a modified version of Freeplane"),
   and Freeplane's startup log line (one extra line `zplane_version = 0.1.0-alpha`). Freeplane's own
   `freeplane_version`, `FreeplaneVersion`, file formats, the update check and the profile are unchanged.
2. **The commas.** Find why the splash shows "1,13,4": capture the stock splash from the base (before stage 13 the
   text was white on the stock image) and say whether it is the font subset lacking ".", a locale format, or
   something else; fix it so the version reads with dots, with the least change (if it is the font, draw the version
   in a font that has the glyph; keep the look).
3. **Menu-bar name.** The Mac menu bar and Dock tooltip say ZPlane when started from `BIN/freeplane.sh`: change
   `-Xdock:name` (and, if needed for macOS 15+, `apple.awt.application.name`) in `freeplane_framework/script/freeplane.sh`
   only; leave `mac.dist.gradle` (the stock app bundle) alone and say so. Capture the menu bar if the session can
   (stage 13 could not take screenshots; then report the JVM arguments of the launched process from `ps`).
4. **`ZPLANE.md`**: the version scheme above, and this stage's changes with the date.

## Allowed files

`freeplane.properties` (the new key and its notice), `FreeplaneSplashModern.java`, `AboutAction.java`, the startup log
line's file (name it), `freeplane_framework/script/freeplane.sh`, a new resource if item 1 needs one, a font file only
if item 2 needs one (with its licence beside it), `ZPLANE.md`, `docs/stages/stage-14-REPORT.md`. Modification notices
in every existing file you change, as stage 13.

## Definition of Done

As stage 13: `${=G} build -x test` exits 0; the Tests gate passes with stage 13's counts (Clojure plugin 92 with 1
skipped, script plugin 104); one launch on a throwaway profile with captures of the splash (painted by the app, as
stage 13 did) and About, and the profile still `<XDG_CONFIG_HOME>/freeplane/1.12.x`; the in-app acceptance passes;
`git status --short` clean; `git show --stat` lists only allowed files.

## Commit

Message exactly: `ZPlane 0.1.0-alpha: its own version beside Freeplane's, a splash version with dots, and ZPlane in the Mac menu bar`

## Report

`docs/stages/stage-14-REPORT.md` in the commit: base, toolchain, gates with exact output, the comma diagnosis,
captures' paths, Decisions, Deviations, Open questions.

## Blocked protocol

As stage 13.
