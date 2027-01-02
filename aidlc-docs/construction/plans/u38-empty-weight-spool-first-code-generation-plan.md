# U38 — Code Generation Plan

**Unit**: U38 — use the spool's own empty weight first ([[UI-80]], issue #25, PR #26)
**Opened**: 2026-12-30, approved by the maintainer after the issue and PR were evaluated.
**Per-unit gate**: FD / NFR-R / NFR-D / Infra-D **SKIP**. One line in
`FormMapping.fromSpoolman` plus tests. No new components, data or UI.
**Baseline**: `v2` `cd35cad` (= `origin/v2`), 2.5.1 (121).

---

## §1 Cause

`FormMapping.fromSpoolman` took the filament's `spool_weight` before the
spool's. UI-40 (2026-06-20) chose that order to match Spoolman's edit page.
That page had a bug: on load it overwrote the spool's value with the
filament's. Spoolman 0.23.0 fixed it (`client/src/pages/spools/edit.tsx`, tags
0.22.1 and 0.23.0 compared). Spoolman's `measure()` uses the spool's value first
in all three versions checked (0.22.1, 0.23.0, 0.27.1).

Effect: Measured subtracts the wrong empty weight, so Save stores a wrong
remaining weight. A spool also could not be set to its filament's default: the
form already showed that value, so Save saw no change.

## §2 Decisions

| # | Decision | Answer |
|---|---|---|
| D1 | Order | **Spool, filament, vendor.** Reverses UI-40; keeps the vendor fallback from U32 B2. |
| D2 | Spool value of 0 | Kept as a real value (a refill with no spool), as Spoolman 0.27.1 does. |
| D3 | PR #26 | Same fix, but it targets `main`, conflicts with `v2`, and leaves two tests and the comment on the old order. Rebuilt on `v2`; contributor credited as co-author in the commit. |
| D4 | Remaining weights already saved wrong | Not corrected: the app can't tell which ones. Weigh the spool again. |

## §3 Steps

- [x] S1 `FormMapping.kt`: order swapped, comment rewritten.
- [x] S2 Tests: two `FormMappingTest` cases turned round, one added for 0;
      one added in `SaveToSpoolmanUseCaseTest` (untouched Save sends nothing;
      setting the filament's default is sent).
- [x] S3 Full unit tests + debug build: 821 tests, 0 failures.
- [x] S4 Lint passed.
- [x] S5 Independent review: safe. One low edge case, §4; one comment made exact.
- [x] S6 Phone check (2027-01-01, debug 2.5.1, Spoolman 0.27.1): a spool with
      own 152.1 g and filament 122 g shows Empty spool 152.1 and Measured
      196.05 for 43.95 g left. Nothing saved.
- [x] S7 Commit, push, reply on #25, close PR #26 (approved by the maintainer
      2027-01-01). #25 stays open until the release.

## §4 Known edge case (from the review)

Open a spool, tap the X on Spool, then Save as a new spool: the new spool gets
the old spool's own empty weight (before U38: the filament's default). The X
keeps the form on purpose, and price already carries over the same way. The
value shows in More details. Left as is unless the maintainer wants it reset.

Second case, found in the 2.5.2 review: open a spool, tap the X on **Filament**,
change the colour, Save. The new filament's **default** becomes that spool's own
empty weight, and later spools copy it. Not a reason to hold 2.5.2; fix proposed
in U39 (D12).
