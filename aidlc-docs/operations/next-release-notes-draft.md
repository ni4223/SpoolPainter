# Next release — draft notes: 2.4.2 (versionCode 118)

**Status**: 2.4.2 sections shipped (118, Open testing); U31 + U34 in **2.4.3 / 119**, see `v2.4.3-release-notes.md`. U35 + U29 in **2.5.0 / 120**, see `v2.5.0-release-notes.md`. U36 + U37 in **2.5.1 / 121**, see `v2.5.1-release-notes.md`. U38 in **2.5.2 / 122**, see `v2.5.2-release-notes.md`. U39 + U40 in **2.6.0 / 123**, see `v2.6.0-release-notes.md`. Save flicker fix in **2.6.1 / 124**, see `v2.6.1-release-notes.md`. Version decided 2026-11-22 by the maintainer ("just next
version"): **2.4.2 / versionCode 118** (117 was uploaded, then blocked at review), set in `app/build.gradle.kts`. 116 /
2.4.1 is on Open testing; Production is on 2.3.1. Final Play text, character
counts and track split are written at upload time, following
`v2.4.1-release-notes.md`.
**Update 2026-11-29**: 118 is uploaded and on Open testing (maintainer). The
2.4.2 sections below are shipped; only the last section is still to come.

## Fixes

- **U33 / UI-75 — transparent Spoolman colours.** A filament whose colour has
  transparency below 100% in Spoolman now shows its real colour in the form and
  in the spool and filament lists (was a different colour, or a grey circle).
  Saving no longer overwrites that colour or drops its transparency; picking a
  new colour keeps the transparency. Tags still get the plain colour.
- **U32 / UI-74 — weight edits on an existing spool (#12).** Save is no longer
  greyed out for filaments without a nozzle temperature or colour in Spoolman;
  the material's default temperatures are used. When Save is disabled the app
  says why. Measured uses the vendor's empty-spool weight when the filament and
  spool have none, and asks for one otherwise. A remaining weight above the
  spool's starting weight (overfilled 1 kg spools) is now saved exactly. Save
  says "No changes" instead of "Updated" when nothing changed, and shows an
  error when Spoolman rejects it. Also: spools with no starting weight in
  Spoolman now take weight edits (they were rejected); picking a filament hotter
  than the material's default range no longer blocks Save; and Save no longer
  rewrites a filament's own nozzle or bed temperature with the material default
  (it only sends temperatures you changed).
- **U28 / UI-70 — Snapmaker tags (#10).** New Snapmaker spools (e.g. PETG
  Translucent) read again: the app knows all of Snapmaker's current material
  and type codes, including Starlight and Aero (sub types 9-16 contributed by
  studiofuga, PR #13). A tag with a code the app doesn't know yet still reads;
  for an unknown material it asks you to pick one.

## Changes

- **Settings → Support the project**: the Snapmaker coupon code is removed
  (maintainer, 2026-11-22). The Polymaker and Snapmaker shop links stay. Also
  removed from the README.
- **Manifest**: NFC and portrait are optional (Play availability check). On a
  device with no NFC, Read and Write say so; Spoolman editing still works.

## Next version (after 2.4.2): merged, not released

118 is already on Open testing, so these go in **2.4.3 / versionCode 119**
(maintainer, 2026-11-29).

- **U31 / UI-73 + UI-56 — NFC no longer gets stuck (#18; PRs #21 and #22 by
  printing-enthusiast).** If a read or write goes wrong, Read and Write work
  again straight away instead of needing an app restart. A slow write is no
  longer cut off halfway, which left the tag written but Spoolman not updated.
  A Read right after a Write waits for a tap instead of calling the tag blank.
  The "Linking tag to spool" step can be cancelled with the Write button.
- **U34 / UI-76 — a vendor tag you said no to is forgotten.** After you press
  Cancel on "Move it", the app no longer keeps that tag ready to map, so the
  Write button doesn't turn into Map tag and offer the same move again without
  a tap. The ✕ on the Spool field also forgets a read vendor tag; read it again
  to map it.

## Next version (after 2.4.3): committed locally, not pushed

Not released. Version not decided (next after 2.4.3 / 119).

- **U35 / UI-64 — new blank NFC stickers can be written.** A sticker that has
  never been formatted (Android lists it as `NdefFormatable`) is no longer
  refused as a vendor tag. The app shows it as blank and Write formats it and
  writes the spool, so NFC Tools is no longer needed first. **Not yet checked on
  a device** (no unformatted sticker to hand); do that before the build.
