# U40 — Code Generation Plan

**Unit**: U40 — archive a spool from the app ([[UI-15]], [[UI-36]])
**Opened**: 2027-01-01. Planning only. **Awaiting approval; no code yet.**
**Per-unit gate**: FD / NFR-R / NFR-D / Infra-D **SKIP**. One button, one
confirmation box, one field on the existing spool PATCH.
**Reviewed** by an independent agent 2027-01-01; its points are worked in.
**Baseline**: `v2` `5759675` plus U39. Ships in the same release as U39.

---

## §1 What is wanted

An Archive button, with a pop-up saying it can't be undone from the app and that
unarchiving is done in Spoolman. Today archiving means opening Spoolman.

Already in place: the Spool picker hides archived spools, and `patchSpoolFields`
sends the PATCH. Spoolman stores `archived` as true or false on the spool
(0.22.1 and 0.27.1 checked).

## §2 Decisions

| # | Decision | Answer |
|---|---|---|
| D1 | Where | A small **Archive** button under Price, on the right, at the end of Filament metadata. It looks like the header's Clear button (maintainer's choice). Full width just above Update was too easy to tap by accident; grey text beside the Others heading was too hard to find. |
| D2 | When shown | Only with a saved spool selected that isn't archived already. Greyed out while the app is busy, **a Save is running**, or the server can't be reached. |
| D3 | Pop-up | The app's existing box (`AlertDialog`, as the tag storage switch). Title: **Archive this spool?** (always one line; the number means little to the user and long names would wrap) Text: **This can't be undone from the app. You'll need to unarchive it in Spoolman.** Under it, in small text: **Its tags can still be used on another spool later.** Buttons: **Cancel**, **Archive**. Kept this short so the box stays small. The box stays open with both buttons greyed out until the request ends, so nothing else can be picked meanwhile. |
| D4 | After it works | The form is cleared as the Clear button does, the spool leaves the picker, message "Spool #12 archived." |
| D5 | If it fails | The box closes, an error message shows, and the form stays as it was. No reply or a time-out may still have archived it, so that message is: **Couldn't confirm the archive. Pull down to refresh.** |
| D6 | Unsaved edits | Not saved: Archive only archives. |
| D7 | NFC tags | Stay linked. Reading the tag still opens the archived spool (as today). Writing it to another spool asks to move it (as today). |
| D8 | Unarchive in the app, archiving filaments | **No.** |

## §3 Steps

- [x] S1 `SpoolPatchBody`: `archived`. Sent only by Archive.
- [x] S2 `MainViewModel.kt`: ask, cancel and confirm handlers. Confirm archives
      the spool named in the box, not whatever is selected by then; it can't run
      twice or together with a Save, and has the same time limit as Save.
- [x] S3 `MoreDetailsExpander` and `MainScreen`: the button and the box.
- [x] S4 Tests: nothing is sent before Archive is confirmed; Cancel sends nothing;
      the PATCH holds only `archived`; success clears the form and drops the
      spool from the picker; failure and time-out keep the form; a double tap sends
      one request; no button for a new or an archived spool; greyed out during a
      Save; the box stays until the reply; the spool in the title is the one sent;
      moving a tag off an archived spool asks first, in both tag stores.
- [x] S5 Full unit tests, lint, debug build, independent review.
- [x] S6 (maintainer, 2027-01-01) Phone check on a test spool the maintainer agrees to, then unarchive it
      in Spoolman.
- [ ] S7 Docs, commit, push (needs the maintainer's OK).
