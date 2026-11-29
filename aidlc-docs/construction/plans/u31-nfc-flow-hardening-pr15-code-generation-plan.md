# U31 — Code Generation Plan

**Unit**: U31 — NFC flow hardening from external PR #15, split and fixed (UI-73)
**Opened**: 2026-11-22 (planning only, Part 1). **Complete 2026-11-29** (merged as #21 + #22).
**Per-unit gate**: FD / NFR-R / NFR-D / Infra-D **SKIP**. The code is an external
contribution; this unit is: ask for a split and one fix, review, verify, merge.
**Source**: GitHub #18 (printing-enthusiast), external **PR #15** (same author),
branch `fix/nfc-wedged-flows-hung-tag-io`, head `0363733`, targeting `main`.
**Maintainer decision 2026-11-22**: *"we ask them to fix it"*.
**This plan is the single source of truth for U31.**

---

## §1 What PR #15 is: three layers, as described in the PR

- **Layer 1, crash guard.** `runNfcFlowSafely` on all six flow launches (returns
  to Idle, disarms, honest snackbar; rethrows `CancellationException`).
  `MoveOnBindConfirmerImpl` supersedes an overlapping request instead of
  throwing. `PairingVendorUidOnly` becomes cancellable. The `_lastSeenTag` buffer
  is cleared on write-path terminal transitions, which fixes [[UI-56]].
- **Layer 2, split timeouts.** `NfcRepository.awaitTerminal(tapWaitMs,
  ioGraceMs)`: the UX budget bounds only the wait for the tap, and tag I/O gets a
  separate 30 s grace. Fixes "tag written, Spoolman never patched" (the outer 15 s
  `withTimeoutOrNull` at `MainViewModel.kt:679` covers the whole use case today).
- **Layer 3, watchdog + re-arm.** `TagIoWatchdog` force-closes a tech after
  8 s / 12 s; after a grace blowout the repository re-registers foreground
  dispatch.

The PR body offers: *"Happy to split this into separate PRs per layer if you
prefer."*

## §2 Verified (2026-11-22, static review, not run)

- **Layer 1 regression (verified by code read):** the PR clears `_lastSeenTag`
  *before* the `NfcResult.Error` transition (PR `NfcRepository.kt:366/377/384`).
  The use cases read the UID from that buffer *after* the Error
  (`CreateAndPairUseCase.kt:173-179`; also `TwoTagUseCase.kt:60-69`,
  `RawWriteUseCase.kt:53`). Effects:
  - a failed write on an unread vendor tag no longer pairs its UID;
  - a second-tag vendor reroute sends an empty UID, which Spoolman rejects;
  - the NTAG213 "too small" case says "Paired only" though nothing was paired.
- **Layer 3 does not do what it claims (verified by code read):**
  - `withTimeoutOrNull { runInterruptible { ... } }` waits for the block to
    return, so `closer.closeRegistered()` runs only *after* the blocking call has
    finished. It cannot abort a hung `connect()`.
  - A write that finishes after the budget is reported as failed.
  - The tests use a fake that unblocks on interrupt, so they never model a real
    hang.
  - The re-arm fires only after a consumed tap plus an I/O timeout, which is not
    [[UI-53]]'s symptom. It also runs off the main thread, so it may crash
    (inferred).
- **Base:** `main` at `f197de3` (2.3.1), 19 commits behind `v2`. One mechanical
  conflict in `MainViewModel.kt` (U27 `canClear`, UI-54 `TAG_REDERIVE`).
- **Layer 2 limit (not a bug):** the tap/I-O split covers writes only. On Read, the
  vendor decode still counts against the tap wait.
- No 2.3.2-2.4.1 commit touched `hardware/` or `domain/usecases/`, so every bug
  PR #15 targets is still present on `v2`.
- **Stacking:** PR #17 and PR #20 are stacked on PR #15, so they will need
  rebasing once PR #15 is split.

## §2b Review of the split PRs (2026-11-29, static, verified by code read)

**S3 criteria**
- **UID survives a failed write.** `NfcResult.Error` has `uid: CardUid? = null`.
  All three write-path Error sites in `runWriteThenVerify` pass `raw.uid` (vendor
  pre-block, `NonNdefTagException`, write throw). `CreateAndPairUseCase`,
  `TwoTagUseCase` and `RawWriteUseCase` read `outcome.uid`, not the buffer. The
  standalone-verify Errors carry no UID, but no use case arms `NfcIntent.Verify`,
  so they are unreachable from these flows.
- **`runNfcFlowSafely` rethrows `CancellationException`**: yes. No bare
  `withTimeout(` in `app/src/main`, so no `TimeoutCancellationException` can slip
  past the guard.
- **No Layer 3**: no `TagIoWatchdog`, no dispatch re-registration in either PR.
- **No Gradle files** changed in either PR.
- Regression test `NfcRepositoryErrorUidPairingTest` uses the real
  `NfcRepository` and the techList `NfcA`, `MifareUltralight`, `Ndef`, as asked.

**Merge #21 then #22** (trial in a scratch worktree): 4 textual conflicts, all in
`MainViewModel` (Read, CreateAndPair, RawWrite, TwoTag launches). Each is #21's
`runNfcFlowSafely { … }` wrapper against #22's `withTimeoutOrNull(SAFETY_TIMEOUT_MS)`.
Correct resolution: **keep the wrapper and use `SAFETY_TIMEOUT_MS` inside it.**
#22's PR body says "the intended resolutions are exactly this PR's hunks on top
of #21". Taken literally, that **drops the Layer 1 guard from those 4 flows**. Save
and both vendor UID-only paths keep `writeTimeoutMs` (HTTP-only), as intended.

**Notes (not blockers)**
- **N1**: after a successful write, #21 disarms right away, so the repository
  state goes Success → Idle at once. `VendorTagHint.showChip` keys on
  `state.nfc is Success`, and `observedTagKind` is set from a `nfc.state` Success
  collector (a StateFlow, so a quick Success → Idle may be conflated). With
  Spoolman the chip stays on because a spool is selected. In no-Spoolman Raw
  write it may hide sooner. Check on device (S5).
- **N2**: the Write toggle now cancels `PairingVendorUidOnly` mid-HTTP. A PATCH
  that already reached Spoolman stays applied, and the app shows no message.
  Same class as the existing timeout case.
- **N3, copy**: the new timeout snackbars read "No tag tapped. Try again. Lift
  the tag off the phone first, then tap it again." That is long, and "No tag
  tapped" next to "lift the tag" reads as a contradiction. Maintainer's call.
- **N4**: on Read, the vendor decode still counts against the 10 s tap wait
  (known, §2).

## §3 Decisions

- **D1 — fallback if there's no reply.** Recommended: wait **3 weeks** after
  posting S1, then take Layers 1-2 into our own commits with a `Co-authored-by`
  trailer for printing-enthusiast.

## §4 Steps

- [x] **S0** — Prerequisite: Android SDK on this Mac (see U28 S0). Installed
  2026-11-22.
- [x] **S1** — Posted 2026-11-22 at the maintainer's instruction ("tell em about the issues now"):
  https://github.com/ni4223/SpoolPainter/pull/15#issuecomment-7085706466. Every claim
  re-verified against the code before posting. D1's 3-week fallback starts now
  (until about 2026-12-13).
- [x] **S2** — Arrived 2026-11-24: **PR #21** (Layer 1, head `a8a0446`) and
  **PR #22** (Layer 2, head `61381a0`), both based on the `v2` tip `c4f9097`. PR #15
  closed. The request was:
  - **PR-A, Layer 1**, with the UID fix (carry the UID in `NfcResult.Error`) and
    a regression test against the real `NfcRepository` with a realistic NTAG
    techList (`NfcA`, `MifareUltralight`, `Ndef`), not the `[Ndef,
    NdefFormatable]` fixtures that [[UI-64]] flags;
  - **PR-B, Layer 2**, as-is.
- [x] **S3** — Review each against `v2` (static first): UID survives a failed
  write; `runNfcFlowSafely` rethrows `CancellationException`; no Layer 3 code
  slipped in; no Gradle build files changed. **Done 2026-11-29: all four pass.**
  Details, merge resolution and notes in §2b.
- [x] **S4** — On each PR branch: `testDebugUnitTest`, `lintDebug`,
  `assembleDebug`. **Done 2026-11-29, all green:** #21 706 tests, #22 702, the
  resolved merge (#21 then #22, §2b) **714** (694 + 12 + 8), 0 failures. Lint 0
  errors, 331 warnings on all three. Debug APKs built.
- [x] **S5** — On-device checks. **Done 2026-11-29** on the moto g stylus 2025 /
  Android 16, debug build of the resolved merge (scratch `83be39c` = #21 + #22 +
  §2b resolution). Not done on device, by the maintainer's choice: the slow-write
  case (can't be made on purpose; covered by `NfcRepositoryAwaitTerminalTest`),
  second-tag pair with a second NTAG (no second sticker), and N1 (cosmetic).
  Found on the way, not from these PRs: [[UI-76]].
  - [x] *(first-tag half passed 2026-11-29: MIFARE Classic `CDAEC035` linked to
    #137, `card_uids` = `0447B693DA2A81,CDAEC035`, prompt shown; no other spool
    had the UID. Second-tag half passed 2026-11-29: Pair another, then
    Snapmaker tag `BDAEC035` (owned by real spool #44) brought up the "Move it"
    sheet, seen by the maintainer, who pressed Cancel. The sheet needs the
    non-empty UID to find #44, so the UID reached the vendor re-route. #44 and
    #137 `card_uids` unchanged afterwards.)*
    Write with a spool selected, tap a **vendor** tag: nothing is written to
    it (blocked by design, FR-4.7), but its UID is still linked to the spool and
    the "Pair another" prompt appears. Same for a vendor tag as the second tag.
    (#21 clears the last-seen buffer at this moment, so the UID must now come
    from the Error. Reworded 2026-11-29: "failed write on a vendor tag" was
    wrong, vendor tags are never written.)
  - [x] an **NTAG** write that really fails (lifted mid-write) still links the
    UID. *Passed 2026-11-29 13:25: `0447B693DA2A81` (NfcA, MifareUltralight,
    Ndef) on #137, `Ndef.writeNdefMessage IOException` as the tag was pulled,
    then PATCH #137; `card_uids` = `CDAEC035,0447B693DA2A81`. (The NTAG had been
    removed from #137 beforehand, with the maintainer's OK, so the re-link is
    the app's.)*
  - [~] a slow or marginal write ends with Spoolman patched, not "No tag tapped" *(skipped on device, unit-tested)*;
  - [x] a Read right after a Write is not reported as blank ([[UI-56]]).
    *Passed 2026-11-29: write on #137 at 13:28:44, then Read showed "Tap a tag to
    read" and waited (maintainer); the next tap at 13:29:20 was taken in
    `ReadingForPair`.*
  - [x] normal read, write, pair unchanged (seen during checks 1-3); second-tag pair seen with a vendor tag only.
- [x] **S6** — GitHub (approval needed): merge PR-A and PR-B into `v2`.
  **Approved 2026-11-29** ("I merge both"). Merged locally: `7f942e3` (#21),
  `8529d05` (#22, §2b resolution). `app/` is identical to the device-tested
  tree `83be39c`. Pushed 2026-11-29 (`a857ff9`); GitHub shows both PRs MERGED.
- [x] **S7** — Docs: UI-73 and UI-56 state, release notes, `aidlc-state.md`.
  **Done 2026-11-29.** Replies posted with the maintainer's OK (the maintainer cut
  the part about NFC going dead): #18 comment 7263123892 ("Thanks for the fixes.
  #21 and #22 are merged into `v2` and will be in the next release."), #22
  comment 7263124138 (the conflict resolution). #18 left open, no reason given.
  *Original S7 text, superseded:*
  Reply on #18: Layers 1-2 are fixed; the "dead until restart" symptom is
  [[UI-53]], still open with its own plan
  (`construction/plans/parked-ui53-nfc-dispatch-rearm-plan.md`).

## §5 Request posted on PR #15 2026-11-22 (text as posted)

> Thanks for this, and for the detailed write-up. Yes please, split it per layer,
> and base both PRs on `v2`. That's the development branch; `main` is the release
> line and is 19 commits behind.
>
> **Layer 1**: keep, with one fix. Clearing `_lastSeenTag` before the
> `NfcResult.Error` transition breaks UID pairing on failed writes, because
> `CreateAndPairUseCase`, `TwoTagUseCase` and `RawWriteUseCase` read the UID from
> that buffer after the Error. Could you carry the UID in `NfcResult.Error`
> instead, and add a regression test against the real `NfcRepository` with a
> realistic NTAG techList (`NfcA`, `MifareUltralight`, `Ndef`)?
>
> **Layer 2**: keep as is.
>
> **Layer 3**: please leave it out for now. `withTimeoutOrNull` waits for the
> `runInterruptible` block to return, so `closeRegistered()` only runs after the
> blocking call has already finished; it can't abort a hung `connect()`. It also
> reports a write that completes after the budget as failed. The dispatch
> re-registration doesn't match the restart-only symptom I've traced (dispatch
> silently not re-armed, with no consumed tap), and I have a separate fix planned
> for that.
>
> PR #17 and #20 are stacked on this one, so they'll need rebasing onto the new
> base too.

## §5a Not in scope

- Layer 3 (watchdog + dispatch re-arm).
- [[UI-53]]: separate unit, parked plan.

## §6 Release

No version decided. The next Play upload needs **versionCode 117 or higher**.
