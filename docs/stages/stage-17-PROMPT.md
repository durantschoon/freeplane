# Stage 17: ZPlane's splash puts its top edge on the screen's vertical centre

Host: mac (minius). Same preamble and rules as stage 15 (JDK 21, `--max-workers=2`, `--no-daemon`, build only in your
worktree, `git -c commit.gpgsign=false commit`, never push, never `--no-verify`, never `git stash`). **No Freeplane
launch** (Durant's launch gate); he checks it after rebuilding.
Needs: as stage 15.

**Branch.** `stage-17`, based on `zplane` at the SHA in the launch message (after stage 16 merges, if it has; the
coordinator says); merged into `zplane`.

## Motivation (Durant, 2026-12-21)

ZPlane's scripts stack a four-bar loading splash with this splash. Durant: "put the old one with its top line at the
vertical center and put the new one with it's bottom line at the vertical center". The scripts' side is
freeplane-customizations stage 38.

## The change

`freeplane/src/main/java/org/freeplane/main/application/FreeplaneSplashModern.java` (lines 68-70 today centre it on
`getScreenSize()`): keep x centred; set y = screen.height / 2 (integer division), so the splash's top edge sits on the
vertical centre. Clamp so its bottom stays on the screen (say whether it ever needs to on 1512x982: 491 + 210 < 982).
Add a modification notice and a `ZPLANE.md` entry. No other change.

## Allowed files

`FreeplaneSplashModern.java`, `ZPLANE.md`, `docs/stages/stage-17-REPORT.md`.

## Definition of Done

`${=G} build -x test` exits 0; the Tests gate with stage 15's counts; Java 8 API; clean status; `git show --stat` only
allowed files.

## Commit

Message exactly: `ZPlane: the splash's top edge sits on the screen's vertical centre`

## Report

`docs/stages/stage-17-REPORT.md` in the commit: base, gates, Deviations.
