# Stage 15: the About dialog's ZPlane line stands apart from the credit below it

Host: mac (minius). Same preamble and rules as stage 14 (`docs/stages/stage-14-PROMPT.md`, by reference to stage 13):
JDK 21, `--max-workers=2`, `--no-daemon` (other sessions' Gradle daemons may run; never `--stop`), build only in your
worktree, `git -c commit.gpgsign=false commit`, never push, never `--no-verify`. **No Freeplane launch in this stage**:
Durant asked that test windows not be opened (they take his keyboard) until a background-launch fix lands; the
in-app acceptance and captures are skipped, and he checks the dialog himself after rebuilding.
Needs: as stage 14.

**Branch.** Your worktree is on `stage-15`, based on `zplane` at the SHA in the launch message; the coordinator merges
it into `zplane`.

## Motivation (Durant, 2026-12-21)

About the About dialog: "as for the new line about Zplane as the first line, can we put a newline after it? currently
the following text is bold and our newly added 1st line is not". `AboutAction.actionPerformed` adds the first line
("ZPlane 0.1.0-alpha, a modified version of Freeplane") as a plain message, then the credit as an HTML message, which
the look and feel renders bold, directly below it.

## The change

In `freeplane/src/main/java/org/freeplane/features/help/AboutAction.java`: one blank line of space after the ZPlane
line, before the credit (an empty message or a vertical strut of one text line's height; use whatever the dialog's
other messages already use for spacing if anything, and say which). Nothing else changes in the dialog: no font or
weight change to either line. Add this stage's line to the file's modification notice and to `ZPLANE.md`'s list of
changes.

## Allowed files

`AboutAction.java`, `ZPLANE.md`, `docs/stages/stage-15-REPORT.md`.

## Definition of Done

`${=G} build -x test` exits 0; the Tests gate passes with stage 14's counts (Clojure plugin 92 with 1 skipped, script
plugin 104); Java 8 API on added lines; `git status --short` clean; `git show --stat` lists only allowed files.

## Commit

Message exactly: `ZPlane: a blank line separates the About dialog's ZPlane line from the credit`

## Report

`docs/stages/stage-15-REPORT.md` in the commit: base, gates with exact output, the spacing chosen, Deviations.
