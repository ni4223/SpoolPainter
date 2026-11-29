# U34 — Code Generation Plan

**Unit**: U34 — a declined vendor tag stays "to map" ([[UI-76]])
**Opened**: 2026-11-29. Decisions answered 2026-11-29; Part 2 started on the
maintainer's "fix it before we release". **Code done, device-checked 2026-11-29.**
**Per-unit gate**: FD / NFR-R / NFR-D / Infra-D **SKIP**. Small state fix inside
`MainViewModel`, no new components or data.
**Maintainer**: "lets fix thT UI 67 BEFORE WE RELEASE" (read as UI-76; UI-67 is
the Clear button, shipped in 2.4.1). Release 2.4.3 / 119 waits for this unit.
**Baseline**: `v2` `7d30ebb`, 714 tests green.

---

## §1 Cause (verified by code read on `v2`)

The app has one "remembered vendor tag": `observedTagKind = Vendor` plus
`observedTagUid`. While it is set, the banner says "Vendor tag … Tap Save to pair
it with the selected spool", the Write button reads **Map tag**, and Map tag links
that UID with **no new tap** (`onWriteTapped` → `launchVendorUidOnlyPair`).

It gets set in two places:
- **Read** of a vendor tag (the `nfc.state` Success collector). Intended: the
  U13 flow is "read the vendor tag, pick the spool, Map tag".
- **Pair another → vendor tag** (`applyTwoTagResult` `VendorTagRejected`, sets
  both fields before the re-route, since U7, `665b362`). Not needed: the re-route
  passes the UID directly to the use case.

It is cleared only by **Clear** (`MainUiState.cleared()`) or a **successful**
pair. Not by Cancel on "Move it" (`VendorUidOnlyPairResult.Cancelled("repair
declined")` only returns to Idle), and not by the ✕ on the Spool field
(`onSpoolSelected(null)` clears spool fields only).

So after Pair another → vendor tag → "Move it" → Cancel, the tag the user said no
to becomes the remembered tag, and Map tag re-offers the same move on any spool.

## §2 Decisions (answered 2026-11-29: D1 = recommended, D2 = recommended, **D3 = ✕ forgets too**)

- **D1 — Pair another with a vendor tag.** Recommended: **don't make it the
  remembered tag** (drop the two fields from the re-route). It is used only for
  that one link, so a failure or Cancel leaves the app as it was before.
- **D2 — Cancel on "Move it" after Map tag** (the Read flow). Recommended:
  **forget the tag**. Saying no to the move means "leave it on its spool", so
  there is nothing left to map; reading it again brings it back.
- **D3 — ✕ on the Spool field.** Recommended was keep. **Decided: the ✕ forgets
  the tag too.** Cost, accepted: "read tag, pick the wrong spool, ✕, pick the
  right one" now needs a second Read. Picking another spool straight from the
  dropdown (no ✕) still keeps it, and "Saved spool #N. Finish with Map tag" never
  goes through the ✕ (`onSpoolSelected(null)` has no callers outside the UI).

## §3 Steps

- [x] **S1** — Tests first. **Done**: 6 tests in `MainViewModelTwoTagTest` (all
  in one file; it already has the two-tag and vendor fakes):
  - re-routed vendor pair, declined → `observedTagKind` None, `observedTagUid`
    null, Map tag gone (D1);
  - re-routed vendor pair, Spoolman failure → remembered tag unchanged from
    before the re-route (D1);
  - Read vendor → Map tag → declined → forgotten (D2);
  - Read vendor → Map tag → Spoolman failure or timeout → still remembered, so a
    retry works (D2 scope);
  - Read vendor → ✕ → forgotten (D3);
  - Read vendor → pick a different spool from the dropdown (no ✕) → still
    remembered (guard for the U13 flow).
- [x] **S2** — **Done.** Code in `MainViewModel` only: D1 in `applyTwoTagResult`, D2 in
  `applyVendorUidOnlyPairResult` (`Cancelled` with "repair declined"), D3 in
  `onSpoolSelected(null)`.
- [x] **S3** — Non-vacuity: revert S2 → the D1/D2 tests fail; restore. **Done by
  running the tests before S2**: the 4 fix tests failed (`expected:<None> but
  was:<Vendor>`), the 2 keep-the-tag guards passed.
- [x] **S4** — `testDebugUnitTest`, `lintDebug`, `assembleDebug`. **Done: 720 tests (714 + 6), 0 failures; lint 0 errors, 331 warnings (unchanged).**
- [x] **S5** — **Passed 2026-11-29** (moto g stylus 2025, debug build of the fix):
  1. Write #137 + `CDAEC035` → Pair another → `BDAEC035` → Move it → Cancel:
     **Write tag**, no banner (14:11:47).
  2. Read `BDAEC035` (the app switches to #44, the tag's spool) → pick #137 from
     the list (still Map tag + banner, read off the screen) → Map tag → Move it →
     Cancel: **Write tag** (14:17:20).
  3. Read `CDAEC035` (switches to #137) → ✕: **Write tag** (maintainer, 14:36).
  4. Picking a spool from the list keeps the tag: seen in step 2.
  #44 and #137 `card_uids` unchanged. *Correction to the original step text: a
  Read of a linked tag selects its own spool, so "Read `BDAEC035` → Map tag"
  alone shows no move prompt (the maintainer caught this).* Original text: today's repro (Write #137 + `CDAEC035` → Pair
  another → `BDAEC035` → Cancel) ends with **Write tag**, no banner; Read
  `BDAEC035` → Map tag → Cancel → Write tag; Read `CDAEC035` → ✕ → **Write tag**;
  Read `CDAEC035` → pick #137 from the dropdown → still **Map tag**.
- [x] **S6** — Docs: UI-76 state, release notes, `aidlc-state.md`. **Done 2026-11-29.**

## §4 Release

After U34: **2.4.3 / versionCode 119** (maintainer, 2026-11-29) with U31 + U34.
"Send" scope (GitHub release or build only) still to be answered.
