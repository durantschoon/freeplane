# Stage 14 forecast (sealed before launch)

- fc-14-a (spec-gap, p=0.55): the "1,13,4" commas come from the splash font subset (gentium-subset.ttf lacking the
  period glyph), so the fix changes the font or draws the dots another way, disclosed under Decisions.
- fc-14-b (hidden-coupling, p=0.35): on this macOS the menu-bar name does not follow `-Xdock:name` alone (it needs
  `apple.awt.application.name` or a bundle Info.plist), reported as a deviation or open question.

## Resolution (2026-12-19, merge `ebe4f85c9c` of `stage-14` into `zplane`, commit `1df4b70cbd`; tag `zplane-v0.1.0-alpha`)

- **fc-14-a: 1.** The commas came from the splash font at size: `gentium-subset.ttf`'s period at 20 px antialiases into
  a comma-like mark at 1x (the stock splash shows the same); the subset also lacks "Z", "P", "n", "-". The executor
  draws both splash lines in Georgia instead (REPORT comma diagnosis, Decisions).
- **fc-14-b: 0.** No deviation was needed: `-Xdock:name=ZPlane` plus `-Dapple.awt.application.name=ZPlane` in
  `freeplane.sh` only; the app reads the property as ZPlane. The visible menu bar is unverified by capture (no screen
  recording), left to Durant's eye.
