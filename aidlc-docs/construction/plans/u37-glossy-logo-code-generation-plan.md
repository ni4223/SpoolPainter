# U37 — Code Generation Plan

**Unit**: U37 — glossy main-screen logo that takes the filament colour ([[UI-79]])
**Opened**: 2026-12-26. The maintainer picked the glossy look from mockups,
asked for the colour to stay inside the spool with no outlines, and approved
the change.
**Per-unit gate**: FD / NFR-R / NFR-D / Infra-D **SKIP** (one component, no
new data or flow).

## Decisions

| # | Decision | Answer |
|---|---|---|
| D1 | What takes the filament colour | The windings, the filament seen in the hole, and the NFC waves |
| D2 | What never takes the filament colour | The spool ends: matte black plastic on the dark theme, matte light grey on the light theme (dark ends made black filament one blob there). Steel grey (too silvery) and brown cardboard were tried on the phone and dropped |
| D3 | Halo, glow, rim outline | None |
| D4 | Filament that matches the background | Waves turn grey (contrast 1.4 or less); the filament keeps its colour |
| D5 | No colour picked | Theme outline colour, as before |
| D6 | Splash screen and app icon | Unchanged |

## Steps

- [x] S1 `SpoolPainterLogo.kt`: drawn in code, replacing the tinted
      `spool_logo.xml` (deleted). Same 96dp size and position.
- [x] S2 `MainScreen.kt`: halo logic removed.
- [x] S3 `SpoolLogoColorsTest`: 4 tests.
- [x] S4 Unit tests (819, 0 failures), lint and debug build pass.
- [x] S5 Component rendered off-device in 6 colours on both themes, in a
      temporary project copy. Independent code review: no findings.
- [x] S6 Phone, 2026-12-26: black and white on both themes, red on light. NFC
      waves thickened (16 to 22) at the maintainer's request.
- [x] S7 Maintainer's final OK 2026-12-26; ships in 2.5.1 (121).
