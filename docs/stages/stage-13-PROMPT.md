# Stage 13: the build says ZPlane (window title, splash, About), credits Freeplane and FreeMind, and keeps its profile

Host: mac (minius). Same preamble as stage 12: `J=~/.sdkman/candidates/java/current; export JAVA_HOME=$J PATH=$J/bin:$PATH;
G="./gradlew --max-workers=2 -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=$J"`
(zsh: `${=G}`). JDK 21, 16 GB shared with other agents: `--max-workers=2` on every Gradle call. Commit with
`git -c commit.gpgsign=false commit ...`, never push, never wait on a dialog. Never attach to, send keys to, kill or
rename a tmux session; never `pkill -f freeplane` (Durant's ZPlane runs from this checkout's `BIN/`): stop only the java
PIDs you started. Every Freeplane you launch uses a throwaway `XDG_CONFIG_HOME` under your scratchpad, never
`~/.config/freeplane`, `~/Library/Application Support/freeplane` or `~/.freeplane`, and never nREPL port 7888.
Needs: `~/.sdkman/candidates/java/current/bin/java -version 2>&1 | grep -q '"21'`; `gradlew` and `gradle/wrapper/` in
your worktree (`test -x ./gradlew && test -f gradle/wrapper/gradle-wrapper.jar`; the coordinator copies them in).

**Branch.** Not `clojure-plugin`: that branch is meant for the upstream PR (this README: "remove it from the branch
before opening the upstream PR"), and a rebrand must never reach it. Your worktree is on `stage-13`, based on
`clojure-plugin` at the SHA in the launch message; the coordinator merges it into a new branch `zplane` (created from
the same SHA), which becomes the branch Durant's `BIN/` is built from. Say in the report anything that makes a
`clojure-plugin` → `zplane` merge after later plugin stages harder (files both touch).

Read first: `docs/stages/README.md`; `license.txt` (GPL v2); `freeplane/src/viewer/resources/freeplane.properties`
(`ApplicationName=Freeplane`); `freeplane/src/main/java/org/freeplane/main/application/FreeplaneSplashModern.java`
(it draws `/images/Freeplane_splash.png` and, find out, the version text); `FreeplaneGUIStarter.java` around the
splash; the About action and its resources (find them: `AboutAction` or the `about` text keys); whatever forms the
main window's title (find it: the frame title from the map name plus the application name).

## Motivation (Durant, 2026-12-19)

"can we also change to ZPlane on the splash screen and the window title ... if I fully credit the previous version,
can I do this? Just like Freeplane did after Freemind?" Then, after the GPL conditions were explained (keep every
copyright notice and the licence, mark the changes, credit the origin, ship source with any copy given away):
"yes". The variant built from this fork plus Durant's private customizations is named **ZPlane**; its launcher is
already `ZPlane.app` with its own icon (dot_files `57837e8`).

## The change

1. **Measure first: who reads the name.** List every reader of `ApplicationName` and of any other string that
   carries the product name into a path, a lock, a preference key, a log file name, a single-instance port file, a
   window class, the macOS menu-bar app name (`-Xdock:name`, `apple.awt.application.name`) or the user directory.
   Disposition each: changes (display only) or stays (identity: profile `freeplane/1.12.x`, `single_instance.lock`,
   file formats, `freeplane_version`, the `.mm` header, plugin ids, log names). **The profile directory and every
   on-disk identity stay exactly as they are**; if renaming the display name would move any of them, keep that
   reader on the old value and say how.
2. **Window title** reads ZPlane where it read Freeplane (for example `map.mm - ZPlane`). Capture it.
3. **Splash**: a ZPlane splash. Generate the image in the build or commit a PNG you make with the JDK or Python
   standard library only: the ZPlane mark (the dot_files icon: Broadsheet ink `#211e1a` "Z" outlined in paper
   `#f6f1e7` over the stock flower, an ink rule under it; render from
   `~/.cache/zpdev/zplane-512.png` if present, else draw it), the word "ZPlane", the version line the splash shows
   today, and one small line "based on Freeplane". Same size as the stock splash. Capture it.
4. **About**: first line "ZPlane, a modified version of Freeplane", then "Based on Freeplane <version> by Dimitry
   Polivaev and the Freeplane team (freeplane.org), itself derived from FreeMind. Licensed under the GNU GPL v2 or
   later; modified by Durant Schoon, 2026, source: github.com/durantschoon/freeplane (branch zplane)." Keep everything
   the stock About shows (version, git revision, Java, licence link). Capture it.
5. **Notice of changes** (GPL v2 §2(a)): a top-level `ZPLANE.md` saying what ZPlane is, what this branch changes
   from Freeplane (this stage's list, with the date), and that the licence and all copyright notices are unchanged;
   and the standard one-line modification notice ("Modified by Durant Schoon, 2026-12-19: ...") in the header comment
   of every existing source file you change (a comment in a header is not new Javadoc, so guardrail 5 allows it).
6. Nothing else in the UI is renamed in this stage (menus, dialogs, preferences, help, translations): list the
   remaining user-visible "Freeplane" strings you saw, by file, as the backlog.

## Allowed files

The files that form the title, the splash and the About (name them in the report), the splash image (new or
replaced under the same resource directory), `freeplane.properties` only if item 1 shows it is display-only,
`ZPLANE.md` (new), `docs/stages/stage-13-REPORT.md`. Not yours: `license.txt` and every copyright header's existing
text, plugin code, `1.12.x`/`1.13.x`, every remote, every real profile.

## Ground rules

`docs/stages/README.md` guardrails apply (Java 8, no new Javadoc, functional core). A rename that would move the
profile or break the single-instance lock ⇒ STOP and report under Blocked rather than guess.

## Definition of Done

- `${=G} build -x test` exits 0; the README's Tests gate passes with the stage 12 counts unchanged.
- One launch of the built `BIN/freeplane.sh` (`${=G} --stop` first) on a throwaway `XDG_CONFIG_HOME` under your
  scratchpad: captures of the splash, a window title with a map open, and the About dialog; the throwaway profile's
  path is `<XDG_CONFIG_HOME>/freeplane/1.12.x` (show it) and `single_instance.lock` is written there.
- The in-app acceptance (`freeplane_plugin_clojure/acceptance/`) still passes.
- `git status --short` clean; `git show --stat` lists only allowed files.

## Commit

One commit on `stage-13`, message exactly:
`ZPlane: window title, splash and About say ZPlane and credit Freeplane and FreeMind; profile and file identity unchanged`

## Report

`docs/stages/stage-13-REPORT.md` in the same commit: base, toolchain, every gate with exact output, the item-1
table, captures' paths, Decisions, Deviations, the backlog of remaining "Freeplane" strings, Open questions.

## Blocked protocol

If a step needs a file outside the allow-list, would move the profile or lock, or contradicts a measured statement
above: commit what is green, write the report with `## Blocked` first, and end.
