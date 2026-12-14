# U35 — Code Generation Plan

**Unit**: U35 — blank, never-formatted NTAGs are refused as vendor tags ([[UI-64]])
**Opened**: 2026-12-12. Decisions answered 2026-12-12 (D1 = A, D2 = yes). **Code done
(S1-S4), docs done (S6), committed locally on `v2` 2026-12-12, not pushed. Device
check S5 left open, no unformatted sticker.**
**Per-unit gate**: FD / NFR-R / NFR-D / Infra-D **SKIP**. One ordering fix in
`NfcRepository.classify()` plus test fixtures. No new components or data.
**Maintainer**: "ok, do it but dont push" (2026-12-12), after the UI-64
explanation. Nothing from this unit is pushed until the maintainer says so.
**Baseline**: `v2` `9db7eb6` (local, 1 ahead of `origin/v2` `a7ea07b`), 720 tests.

---

## §1 Cause (re-checked on `v2` 2026-12-12; still present)

`NfcRepository.classify()` (`NfcRepository.kt:443-470`), `records == null` branch,
tests in this order:

```
isMifareClassic               -> Vendor("MifareClassic (vendor-encrypted)")
isMifareUltralight && !isNdef -> Vendor("MifareUltralight (vendor)")   <-- virgin NTAG stops here
isNfcA && !isNdef             -> Vendor("NfcA (vendor)")
isNdef                        -> Blank
isFormattable                 -> Blank                                 <-- never reached by an NTAG
```

A virgin NXP NTAG reports `NfcA, MifareUltralight, NdefFormatable`, so it becomes
`Vendor`. On a Write tap `handleTag` skips the vendor parse and uses this base
classification, and `runWriteThenVerify` (`:339`) refuses it before any I/O.
The format fallback in `NfcAdapterWrapper.writeRecords` (`:79-81`) is never
reached. Regression since `efe1a87` (v2.1.1, U14b). Full write-up: UI-64.

## §2 Facts for D1 (checked 2026-12-12, not inferred)

D1 is about whether the fix could let a real vendor chip be overwritten. Facts:

| # | Fact | Source |
|---|---|---|
| F1 | On a Type 2 tag, Android adds `MifareUltralight` and treats the tag as `NdefFormatable` **only if UID byte 0 is `0x04` (NXP)**, with ATQA `0x0044` and SAK `0x00`/`0x04`. | AOSP `packages/modules/Nfc` main: `NfcTag::isMifareUltralight()`, `nativeNfcTag_doIsNdefFormatable()` (T2T branch) |
| F2 | All 4 bundled Anycubic/Elegoo dumps (OpenRFID) have UID byte 0 = **`0x53`**, not NXP. The BCC check passes, so the UIDs are real. | `app/src/test/resources/vendor-fixtures/{Anycubic,Elegoo}/*.bin`, page 0 |
| F3 | All 4 dumps already have an NDEF capability container (`E1 10 12 00`, page 3). | same dumps, page 3 |
| F4 | Field reports agree: Anycubic on the moto showed `[NfcA]` only (U14b), Elegoo showed `NfcA, Ndef` (U14c). Neither had `MifareUltralight` or `NdefFormatable`. | `aidlc-state.md` U14b notes, `audit.md` U14c |
| F5 | Bambu/Creality/Snapmaker/QIDI are MIFARE Classic and stay on the top branch. The fix doesn't touch it. | `classify()` |

**So**: every known Anycubic/Elegoo chip skips the branch this fix moves, and
classifies exactly as it does today. The only chip the fix could expose is a
vendor tag built on a **genuine NXP NTAG with no NDEF format**. None is known.
On a Read it would still be caught by the magic-byte check (`7B 00 65 00` /
`EE EE EE EE`); on a Write tap there is no such check.

## §3 Decisions (answered 2026-12-12: **D1 = A**, **D2 = yes**)

- **D1 — How far the fix goes.**
  - **A (recommended)**: move `isFormattable -> Blank` to just under
    `isMifareClassic`. Small change; F1-F4 show known vendor chips are unaffected.
    Residual risk: the unknown NXP-based vendor chip above, on a Write tap only.
  - **B**: A, plus a guard on Write. When a tag reports `NdefFormatable`, read the
    chip first and refuse if a vendor parser recognises it. Closes the residual
    risk. Cost: a full chip read before the first write to every new blank tag
    (longer hold), more code and tests.
  - **C**: keep refusing. Doesn't fix the bug. Listed only for completeness.
- **D2 — Realistic test fixtures as the default.** UI-64 found the suite missed
  the bug because every default fixture uses a techList no real NTAG has.
  - **Recommended: yes.** `NfcTestSupport.makeTag` default becomes
    `NfcA, MifareUltralight, Ndef` (formatted NTAG) and `FakeNfcAdapterWrapper`'s
    default read becomes `NfcA, MifareUltralight, NdefFormatable` (virgin NTAG).
    Any test that relied on the old shape gets an explicit techList. 12 test files
    use these helpers.
  - **No**: keep the defaults; realistic techLists only in the new tests.

## §4 Steps (Part 2, after D1 + D2)

- [x] **S1** — Tests first. **Done**: 6 tests in a new `NfcRepositoryBlankNtagTest`
  (own file, not `NfcRepositoryVendorParseTest`), using a new `TechLists` object in
  `NfcTestSupport` with the real shapes. Realistic techLists:
  - virgin NXP NTAG (`NfcA, MifareUltralight, NdefFormatable`, no records): Read →
    `Blank`; Write → `writeRecords` called once → `Success` (the UI-64 bug);
  - formatted NXP NTAG (`NfcA, MifareUltralight, Ndef`): `Blank`, write works (guard);
  - non-NXP Ultralight, Anycubic shape (`NfcA` only): `Vendor`, write refused (guard);
  - MIFARE Classic with `NdefFormatable` (Bambu shape): `Vendor`, write refused (guard);
  - NXP Ultralight with neither `Ndef` nor `NdefFormatable`: `Vendor` (guard);
  - if D1 = B: virgin-shaped tag whose bytes match Anycubic → write refused.
- [x] **S2** — **Done.** `classify()`: `isFormattable -> Blank` moved to just under
  `isMifareClassic`; comments corrected (non-NXP chips are why Anycubic shows `NfcA`
  only, not a moto quirk). `handleTag`'s comment was still accurate, unchanged.
  D2: `makeTag` default = `NTAG_FORMATTED`; `FakeNfcAdapterWrapper` default and
  `simulateRead(uid, records)` = `NTAG_VIRGIN` when records are null, else
  `NTAG_FORMATTED`. One test renamed ("Reading a Blank chip never invokes vendor
  parse" was only true for the old fake shape).
- [x] **S3** — Non-vacuity: run S1 before S2. The virgin-NTAG tests must fail
  (`Vendor(MifareUltralight (vendor))`, no write), the guards must pass. **Done**:
  2 failed exactly so (`expected:<Blank> but was:<Vendor(reason=MifareUltralight
  (vendor)…)>`, `expected:<1> but was:<0>`), 4 guards passed. Extra D2 check: with
  the D2 defaults and the old `classify()`, **7** tests fail (the 2 new + 5 older
  ones in Classifier / ConsumeLastSeen / VendorParse / StateMachine tests), so the
  old suite would have caught UI-64 with realistic fakes.
- [x] **S4** — `testDebugUnitTest`, `lintDebug`, `assembleDebug`. **Done: 726 tests
  (720 + 6), 0 failures; lint 0 errors, 331 warnings (unchanged); debug APK built.**
- [ ] **S5** — **Not done; left open (maintainer: "leave it", 2026-12-12).** Debug build
  installed. Two new stickers were tried with Read tag: `0427B693DA2A81` and
  `042B950FDA2A81`, both NXP and both already formatted (techList had `Ndef`), so
  neither can show the bug. Neither is in Spoolman. The second listed `NfcA` and
  `MifareUltralight` twice (harmless: `classify()` uses `contains`). Regression
  checks (items 2-4) not run. Original step:
  Device check (moto g stylus 2025, debug build). **Needs a virgin
  NTAG**: one that reports `NdefFormatable`. Many new NXP stickers ship already
  formatted and can't show the bug. Reading a tag with another app is safe;
  **writing with any app formats it for good.** Confirm with the `handleTag`
  logcat line (techList) on the first tap.
  1. Read the virgin tag → no vendor banner, button says **Write tag**.
  2. Write a spool to it → success; Spoolman `card_uids` gets the UID (curl check).
  3. Read it again → OpenSpool prefill for that spool.
  4. Regression: a vendor tag (#44 `BDAEC035` or #137 `CDAEC035`) still reads as
     a vendor tag; a formatted NTAG still writes.
- [x] **S6** — Docs: UI-64 state, next release notes draft, `aidlc-state.md`, audit.
  **Done 2026-12-12** (maintainer: "Close U35 locally"). Tests re-run before the
  commit: 726, 0 failures. Committed on `v2`; **not pushed** (maintainer,
  2026-12-12). S5 stays open until a sticker that reports `NdefFormatable` is
  to hand.

## §5 Found while checking D1 (not in U35 scope)

**Elegoo chips are probably not recognised, and a Write would overwrite them.**
The 3 Elegoo dumps carry a valid, readable NDEF message (URI
`https://www.elegoo.com`, page 4). With readable records, `classify()` returns
`Blank` (no OpenSpool record), and the speculative vendor parse in `handleTag`
only runs when `records == null`, so it never runs. The Elegoo filament data sits
at `0x40` (page 16), which an OpenSpool write starting at page 4 would cover.
The static lock bytes are `00 00` (page 2), so the chip is writable.
**Source: fixture bytes + code read only. Not checked on a real Elegoo chip.**
**Logged as [[UI-77]]** (maintainer, 2026-12-12).

## §6 Release

Not decided. U35 goes in the next version after 2.4.3 / 119; listed in
`operations/next-release-notes-draft.md`. Run S5 (or at least items 2-4) before
that release is built.
