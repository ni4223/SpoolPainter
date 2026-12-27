# U36 — Code Generation Plan

**Unit**: U36 — skip spools that arrive with no filament ([[UI-78]])
**Opened**: 2026-12-15. The maintainer asked to log it, fix it and skip such spools
(after the UI-78 explanation). **Code done 2026-12-15: 815 tests, 0
failures (6 new; 4 of them fail without the guard); lint passed; debug APK
built.** Ships in 2.5.1 (121).
**Per-unit gate**: FD / NFR-R / NFR-D / Infra-D **SKIP**. One guard in
`SpoolmanRepository.performHttp` plus tests. No new components, data or UI.
**Baseline**: `v2` `630a29f` (= `origin/v2`), 2.5.0 (120).

---

## §1 Cause

Play crash on 2.4.1 (116), one user: `NullPointerException` in
`spoolPrimaryRow` (`spool.filament.vendor`) while the Spool picker builds its
rows. Gson fills `SpoolmanSpool` without Kotlin's null checks, so a spool
without `filament` arrives with `filament == null`. Full write-up: UI-78.

## §2 Decisions

| # | Decision | Answer |
|---|---|---|
| D1 | Where to guard | **One place**: the success branch of `performHttp`. Every spool reply goes through it (`listSpools`, `findSpoolsByTag`, `getSpool`, `createSpool`, `patchSpool`; checked 2026-12-15, no other spool JSON is decoded). Guarding the picker alone would move the crash to one of the 42 other `.filament.` reads. |
| D2 | A list with such spools | **Drop them, silently** (maintainer's call). The rest of the list loads. |
| D3 | A single-spool reply with no filament | `ParseError` ("Spoolman sent spool #N without a filament"). There is nothing to skip to; the caller already shows parse errors. |
| D4 | Model change (`filament: SpoolmanFilament?`) | **No**: 42 reads in 7 files for a reply real Spoolman never sends. |

## §3 Steps

- [x] S1 `SpoolmanModels.kt`: `SpoolmanSpool.hasFilament()`, null check that
      survives Kotlin's non-null type (cast to `SpoolmanFilament?`).
- [x] S2 `SpoolmanRepository.performHttp`: on success, drop spools without a
      filament from list bodies; a single spool without one becomes
      `ParseError`. Other bodies unchanged.
- [x] S3 Tests (`SpoolmanRepositorySpoolWithoutFilamentTest`), spools built by
      Gson from JSON like the real path: refresh drops the bad spool and keeps
      the good one; `fetchAllSpools` and Card UIDs `findTagHolders` do too;
      `getSpool` returns `ParseError`; good replies unchanged. Fake API:
      `withNativeTags()` must not `copy()` a filament-less spool (the
      constructor's null check would throw in the fake).
- [x] S4 Full unit tests + lint + debug build.
- [x] S5 Docs: UI-78 state, aidlc-state.md.

No device check: real Spoolman can't produce the reply.
