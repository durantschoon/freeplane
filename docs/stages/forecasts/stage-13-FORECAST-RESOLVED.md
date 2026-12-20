# Stage 13 forecast (sealed before launch)

- fc-13-a (hidden-coupling, p=0.45): the display name is not isolated: ApplicationName (or the string the title uses)
  also feeds an on-disk identity (profile dir, lock, log, macOS app name) or many UI strings, so the executor splits
  the property or keeps a reader on the old value, disclosed under Decisions or Blocked.
- fc-13-b (spec-gap, p=0.35): the macOS menu-bar app name stays "Freeplane" (set by the launcher's -Xdock:name or the
  bundle, outside the allowed files), reported as an open question.

## Resolution (2026-12-19, merge `82ecf134cb` of `stage-13` into the new branch `zplane`, commit `fc63d5ae5c`)

- **fc-13-a: 0.** Nothing read `ApplicationName` before the stage (`git grep ApplicationName 03b51f7e4b`, reviewer's
  check 7); the profile comes from `org.freeplane.userfpdir` and the lock from the profile, so the display name
  changed with no split or kept reader.
- **fc-13-b: 1.** The macOS menu-bar name stays "Freeplane", set by `-Xdock:name=Freeplane` in
  `freeplane_framework/script/freeplane.sh` and `mac.dist.gradle`, outside the allowed files (REPORT Open question 1).

Unmodeled pivot: none. Noted: the splash's version reads "1,13,4" (stock code path and font, `gentium-subset.ttf`;
only the colour changed in this stage), to check against the stock splash.
