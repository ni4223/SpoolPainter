# U39 — Code Generation Plan

**Unit**: U39 — show and set a spool's location ([[UI-81]], PR #27 by lodged78)
**Opened**: 2027-01-01. Planning only. **Awaiting approval; no code yet.**
**Per-unit gate**: FD / NFR-R / NFR-D / Infra-D **SKIP**. One form field on an
existing Spoolman property; no new endpoint or stored data.
**Reviewed** by an independent agent 2027-01-01; its six points are worked in.
**Baseline**: `v2` `5759675`, 2.5.2 (122), 821 tests green. Ships after 2.5.2.

---

## §1 What is wanted

PR #27: each spool sits in its own dry box, and Spoolman's location says which
one. The app doesn't show it. The PR adds a text field to Filament metadata.
The maintainer wants it to work like the Brand picker.

PR #27 tried on `v2`: changing a location works. Clearing one sends an empty
PATCH but reports success; a new spool drops the typed location; the X on
Filament leaves the old one on the form; one conflict; no tests.

Spoolman: `spool.location` is plain text, 64 characters at most. A new name
becomes a location once a spool uses it. Nothing has to be created first.

## §2 Decisions

| # | Decision | Answer |
|---|---|---|
| D1 | Control | **Same as Brand**: a dropdown of existing locations with **Other** pinned. Other opens a **Custom** text box for a new name. Reuses `PinnedActionMenu` and `PinnedOtherAction`. |
| D2 | Where | Top of Filament metadata, above Temperature (as the PR). Shown when a Spoolman URL is set; greyed out when the server can't be reached. |
| D3 | The list | Taken from the spools already loaded (archived included): trimmed, blanks and duplicates removed, A to Z (Spoolman's web page stores an empty text for "No location"). No extra request. A location with no spools in it isn't listed; type it under Other. |
| D4 | Empty field | **Not sent, not saved** (maintainer's rule, as Empty spool). After Save, whether or not anything else changed, the stored location shows again and Other closes. Other with an empty box doesn't block Save. To remove a location, use Spoolman. |
| D5 | New spools | The location is sent when the spool is created, for both an existing and a new filament. |
| D6 | X on Spool, X on Filament, picking a filament, vendor tag read | If this drops a **selected spool**, its location is cleared, so a new spool doesn't get the old spool's box. With no spool selected, a location the user picked or typed stays. |
| D7 | Typed text | 64 characters at most. The loaded and the typed location are both trimmed before comparing, so a stored trailing space never causes a change nobody made. |
| D8 | NFC tags | Unchanged. Location is not written to the tag. |
| D9 | Price | Unchanged (maintainer). |
| D10 | PR #27 | Rebuilt on `v2` with lodged78 as co-author, then closed with a short comment (needs the maintainer's OK). |
| D11 | While a Save is running | The picker is greyed out, so a location picked mid-save can't be marked as saved without being sent. |
| D12 | Empty weight when a selected spool is dropped (proposed, from the 2.5.2 review) | Goes back to the filament's default unless the user changed it, so a new spool or filament doesn't inherit one spool's own weight. Same place in the code as D6. |

## §3 Steps

- [x] S1 `SpoolmanRequests.kt`: `location` on `CreateSpoolRequest`,
      `SpoolPatchBody` and `ExpanderOverrides`.
- [x] S2 `SpoolmanRepository.kt`: `createSpoolStep` takes the location; both
      callers pass it.
- [x] S3 `MainUiState.kt`: `location`, `prefilledLocation` and
      `locationIsCustom` (Other is open) on `FormState`; the two new-spool
      branches of `toExpanderOverrides` carry the location.
- [x] S4 `FormMapping.fromSpoolman`: prefill from `spool.location`.
- [x] S5 `MainViewModel.kt`: pick and type handlers, the list (D3), clearing
      (D6, D12), and the state after Save for both `Saved` and `NoChanges` (D4).
- [x] S6 `SaveToSpoolmanUseCase.kt`: send the location only when it isn't empty
      and differs from the loaded one.
- [x] S7 `LocationPicker.kt`, modelled on `BrandPicker.kt` but without its checks
      for a brand named "Other" (they would keep the menu shut and hide a real
      location with that name); wired through `MoreDetailsExpander` and
      `MainScreen`.
- [x] S8 Tests: prefill; change is sent; empty is not sent and reports no
      change; trim; new spool with an existing and with a new filament; D6 and
      D12 with and without a selected spool; list trimmed, no blanks, unique, sorted; the
      menu opens with no locations; a refresh doesn't overwrite a picked location or
      close an open Other; Other left empty then Save shows the stored location
      again; a name typed with spaces and saved twice reports no changes the
      second time; the picker is off during a Save.
- [x] S9 Full unit tests, lint, debug build, independent review.
- [x] S10 (maintainer, 2027-01-01) Phone check: an existing spool shows its location; pick another; type a
      new one; create a spool with one. This writes to Spoolman, so it uses a
      test spool the maintainer agrees to.
- [ ] S11 Docs, commit, push, close PR #27 (needs the maintainer's OK).

## §4 Not in this unit

Location on the main screen or in the spool picker rows, searching or sorting by
location, renaming locations, removing a location from the app.
