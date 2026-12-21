# ZPlane

ZPlane is a modified version of [Freeplane](https://www.freeplane.org), the mind mapping program by
Dimitry Polivaev and the Freeplane team, which is itself derived from FreeMind. ZPlane is built from
the `zplane` branch of <https://github.com/durantschoon/freeplane> together with Durant Schoon's
private customizations. It is modified by Durant Schoon, 2026.

ZPlane is distributed under the same licence as Freeplane: the GNU General Public License, version 2
or (at your option) any later version. See `license.txt`. The licence and every copyright notice in
the source are unchanged. Anyone given a copy of ZPlane is entitled to its complete source code,
which is the `zplane` branch named above.

## Version

ZPlane carries its own version beside Freeplane's: "ZPlane 0.1.0-alpha (based on Freeplane 1.13.4)".
The single source is `zplane_version` in `freeplane/src/viewer/resources/freeplane.properties`.
Freeplane's own `freeplane_version` (`version.properties`), file formats, the update check and the
user profile do not change with it.

- The minor number rises with each batch of features Durant calls done (0.1.0, 0.2.0, ...).
- "-alpha" becomes "-beta" when someone else could install ZPlane from written steps.
- Each release is tagged `zplane-v<version>` on the `zplane` branch (the first: `zplane-v0.1.0-alpha`).

## Changes from Freeplane

On the `clojure-plugin` branch (intended for upstream): the Clojure scripting plugin
(`freeplane_plugin_clojure`). On the `zplane` branch only:

- 2026-12-19: the window title reads "ZPlane" where it read "Freeplane" (the `ApplicationName`
  default in `freeplane.properties` is `ZPlane`; the frame title substitutes it for "Freeplane" in
  the `mode_title` text, and the main frame starts with that name).
- 2026-12-19: a ZPlane splash image (`images/ZPlane_splash.png`, the ZPlane mark, the word "ZPlane"
  and "based on Freeplane"); the version on the splash is drawn in ZPlane ink.
- 2026-12-19: the About dialog opens with "ZPlane, a modified version of Freeplane" and a line
  crediting Freeplane and FreeMind, the licence and this source; everything the Freeplane About shows
  follows unchanged.
- 2026-12-19: ZPlane 0.1.0-alpha has its own version (`zplane_version`), shown on the splash
  ("ZPlane 0.1.0-alpha" top right, "based on Freeplane 1.13.4" in the small line), in the first line
  of About ("ZPlane 0.1.0-alpha, a modified version of Freeplane") and as a line
  `zplane_version = 0.1.0-alpha` in the startup log.
- 2026-12-19: the splash text is drawn in Georgia; the bundled Gentium subset drew the version's
  periods so small at 20 px that "1.13.4" read as "1,13,4", and it has no glyphs for "ZPlane".
- 2026-12-19: started from `freeplane.sh` on macOS, the menu bar and Dock name the program ZPlane
  (`-Xdock:name=ZPlane`, `-Dapple.awt.application.name=ZPlane`). The stock macOS app bundle
  (`mac.dist.gradle`) is unchanged.
- 2026-12-21: in the About dialog a blank line (a vertical space one text line high) separates the
  "ZPlane 0.1.0-alpha, a modified version of Freeplane" line from the credit below it.
- 2026-12-21: a test-only system property, `-Dorg.freeplane.test.hiddenframe=true`, keeps the main
  window from ever being shown, so an automated test run cannot take the keyboard of the person at
  the machine (under macOS Stage Manager a test window took focus, and an iconified one was restored
  on every map switch). Under it there is no splash; the main frame gets its native peer and is laid
  out, so map views and their overlays can be painted offscreen, but `setVisible(true)` is never
  called on it; it reports itself showing, so code that waits for a displayed map view runs; Swing's
  revalidation, which skips windows that are not visible, is done for it by a small repaint manager;
  and the re-show on opening a recent map and the de-iconify on a map-view switch do nothing.
  Without the property nothing changes. It is for test launches only (the freeplane-customizations
  acceptance harness); dialogs a test does not open would still show.
- 2026-12-21: the splash's top edge sits on the screen's vertical centre (x stays centred; y is
  half the screen height, lowered only if the splash's bottom would leave the screen), so ZPlane's
  scripts can put their four-bar loading splash directly above it, its bottom on the same line.

Unchanged on purpose: the user profile directory (`freeplane/1.12.x`), the single-instance lock,
file formats and the `.mm` header, Freeplane's version number, plugin ids, log file names, menus, dialogs,
preferences, help and translations. Each changed source file carries a "Modified by Durant Schoon"
line in its header comment.
