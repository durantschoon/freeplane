# ZPlane

ZPlane is a modified version of [Freeplane](https://www.freeplane.org), the mind mapping program by
Dimitry Polivaev and the Freeplane team, which is itself derived from FreeMind. ZPlane is built from
the `zplane` branch of <https://github.com/durantschoon/freeplane> together with Durant Schoon's
private customizations. It is modified by Durant Schoon, 2026.

ZPlane is distributed under the same licence as Freeplane: the GNU General Public License, version 2
or (at your option) any later version. See `license.txt`. The licence and every copyright notice in
the source are unchanged. Anyone given a copy of ZPlane is entitled to its complete source code,
which is the `zplane` branch named above.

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

Unchanged on purpose: the user profile directory (`freeplane/1.12.x`), the single-instance lock,
file formats and the `.mm` header, version numbers, plugin ids, log file names, menus, dialogs,
preferences, help and translations. Each changed source file carries a "Modified by Durant Schoon"
line in its header comment.
