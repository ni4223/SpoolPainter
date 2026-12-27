# U29 — Code Generation Plan

**Unit**: U29 — Spoolman 0.27 native tags, with a user-chosen migration (UI-71)
**Opened**: 2026-11-22 (planning only, Part 1). **Not started.**
**Status 2026-12-12**: **all decisions answered; ready for Part 2 in a fresh
session.** Built fresh on `v2` (D3); PR #20 to be closed (comment drafted in §6,
not posted).
**Revised**: 2026-12-12 (planning, docs only). New facts from the printer firmware
and Spoolman's source (§0, §2b) broke "native wins" in the 2026-11-22 design.
**Maintainer's new design, 2026-12-12 (§1)**: write both, the user picks which
store the app trusts, warn when they disagree, with a Fix button (D8); switching
the app's store lines all tags up (D7); a tag only in the other store gets the
same warning (D6); built fresh, PR #20 closed (D3). Nothing open except the
small D6 check in "Start here".
**Changed again 2026-12-13 (S12e, built the same evening)**: **one list only**.
Read and Write use the selected list; no mismatch box or Match; switching
copies every tag into the new list; no `card_uids` field while native is
selected. Supersedes "write both", D6, D8 and the S12c/S12d box.

## Start here (fresh session)

0. **2026-12-13 (evening): S12e built** (§4), uncommitted, then the version
   check moved to Settings only (S12e "Version check moved"). Next is S13 on
   the one-list build: don't install until the maintainer says so; the test
   Spoolman at .180 must be restarted first.
1. Read §1 (the design), §3 (decisions), §4 (steps), §4a (what to take from PR #20).
2. ~~Confirm D6 "shows the spool"~~: **answered 2026-12-12, A (show it).**
3. Baseline: `v2` at `fac54c8` or later, 726 tests. **Don't push** until the
   maintainer says so (covers `9db7eb6` and `fac54c8` too).
4. GitHub actions (close PR #20, reply on #19, note on #805) only with the
   maintainer's OK at that moment. Drafts in §6.
5. A Spoolman **0.27** server is needed for S13; see the S13 note.
**Per-unit gate**: FD / NFR-R / NFR-D / Infra-D **SKIP**. The design was decided
by the maintainer 2026-11-22 and is recorded in `ui-followups.md` UI-71. The
2026-12-12 revision asks to change part of it (D5); nothing else is re-opened.
**Source**: GitHub #19 (sibaar), firmware coordination on
paxx12-snapmaker-u1/SnapmakerU1-Extended-Firmware #805 (firmware #867 merged
2026-11-04), external PR #20 (printing-enthusiast). 2026-12-12: firmware
`spoollink.py` (`develop`), Spoolman `v0.27.1` source, Spool Studio v3.1.3 notes
on #805.
**This plan is the single source of truth for U29 Code Generation.**

---

## §0 What changed (2026-12-12)

| # | Finding (source) | Effect |
|---|---|---|
| F1 | The printer uses **one store at a time**. On `card_uids` (its default) it moves a tag by editing `card_uids` only and ignores native tags (`spoollink.py` `_spoolman_add_card_uid` / `_spoolman_remove_card_uid`, and the bind step that unbinds the card from other spools first). | In Both mode, a tag moved **on the printer** leaves our native tag on the old spool. "Native wins" then picks the **old spool**. |
| F2 | The printer's own switch (firmware-config, `spoollink_migrate.py`) **moves** links: it links a native tag and **clears `card_uids`**. It can switch back too. | "Keep `card_uids`" lasts only until the printer is switched. The app's copy and the printer's move don't clash: re-linking a tag to the spool that holds it is a no-op in Spoolman. |
| F3 | The firmware author tried keeping both stores in sync (#767) and dropped it: it "needed stale-entry cleanup and a 'native tag wins' rule, and re-pairing a tag in an app that writes only `card_uids` got undone" (#867 description). | Same problem as F1, already hit by them. |
| F4 | On Spoolman older than 0.27, `GET /api/v1/spool?tag=` **ignores the filter** and returns every spool. Checked: 0.22.1 at 192.168.1.188 returned all 138. | The version gate is load-bearing: a native lookup must never run on an old server. |
| F5 | PR #20 (head `434931a`) still has the 204 bug: `performHttp` is unchanged and maps an empty body to `ParseError`, so a native unlink or move is reported as failed (code read; Retrofit returns a null body for 204). | Part of D3. |

---

## §1 Design (maintainer, 2026-12-12)

Maintainer: "by default we write both (as long as we can tell user have updated
the spoolman), we let user pick the store and if we find discrepancy we fall
back to user selected store and we leave warning on there".

1. **Spoolman older than 0.27, or version unknown**: `card_uids` only, as today.
   No store option shown.
2. **Spoolman 0.27+**: every pair and move writes **both** stores (`card_uids` and
   a native tag). A move takes the tag off its old spool in both stores.
3. **The user picks the store the app trusts** in Settings: `card_uids` (default)
   or Native tags. The setting text says to pick the same as the printer's
   **Spoolman Tag Storage** setting.
4. **Read checks both stores.** Same spool: nothing to show. **Different
   spools: use the picked store's spool and show a warning** naming both. A plain
   Read never writes (as before, [[UI-63]]).

Worked out from the rule above, not asked separately (tell the maintainer):
- A write where the picked store fails is an error. A write where only the other
  store fails is saved, with a warning.
- Native picked but the server is below 0.27 (downgrade): native can't be read,
  so use `card_uids` with a warning. (The printer errors in that case.)
- Switching the pick back to `card_uids` (old D1): the same line-up as D7, the
  other way round (from "when they switch the store, we migrate all the tags").

## §1b Design as decided 2026-11-22 (replaced; kept for the record)

1. **Spoolman older than 0.27**: no store option shown; `card_uids` only, as today.
2. **Spoolman 0.27+, Both (default)**: new pairs write `card_uids` and a native
   tag. Existing tags get a native tag only on re-pair or move, **never on a
   plain Read**. Lookup checks both; **a native tag wins**. ← **fails on F1, see D5**
3. **Switch to native tags**: shown only on 0.27+. Migrates everything behind a
   clear message: copies every `card_uids` UID, **archived spools included**;
   **keeps `card_uids`**; skips a UID found on more than one spool and **lists
   which spools**; tells the user to switch the printer in firmware-config.
4. **After the switch**: **stop writing `card_uids`**; lookup reads native tags
   only. `card_uids` becomes a frozen snapshot (accepted).

Replaced by §1. Point 1 and "never write on a plain Read" carry over. Point 4
("stop writing `card_uids`") is dropped: the app keeps writing both. Point 3's
migration becomes D7.

## §2 Verified 2026-11-22 (line refs re-checked on `v2` `fac54c8`, 2026-12-12)

- **No "remove tag" action exists.** `removeCardUidFromSpool`
  (`SpoolmanRepository.kt:356`) has one caller, move-on-bind
  (`MoveOnBindUseCaseImpl.kt:46`). The only unlink is inside a move.
- Today's lookup (`findSpoolsByCardUid`, `SpoolmanRepository.kt:93`) downloads
  up to 1000 spools with `allow_archived=true` and scans `extra.card_uids` on the
  phone. `card_uids` is a comma-joined string, JSON-encoded (`ExtraCardUidsCodec`).
- The version probe exists: `GET api/v1/info` (`SpoolmanApi.kt:18-19`) through
  `testConnection()` (`SpoolmanRepository.kt:86`), returning `SpoolmanInfo.version`.
- `performHttp` (`SpoolmanRepository.kt:695`) maps a null body to `ParseError`.
  Spoolman's unlink returns **204 with no body**, so an unlink must be allowed an
  empty body.
- Two matches become `Ambiguous` (`ReadAndPairUseCase.kt:81`).
- `Settings` holds one Spoolman `url`, so the store choice is one app setting.
- `appendCardUidToSpool` is at `SpoolmanRepository.kt:330`.

## §2b Verified 2026-12-12

**Spoolman** (source at tag `v0.27.1`; 0.27.0 released 2026-09-25, 0.27.1 2026-10-31):

| Call | Result |
|---|---|
| `POST /api/v1/spool/{id}/tag` `{"uid", "format"?}` | **201**. Re-linking to the spool that already holds it succeeds and changes nothing. |
| …held by something else | **409** `{message, spool_id}` or `{message, filament_id}`: a tag can be linked to a **filament** too. |
| `DELETE /api/v1/spool/{id}/tag/{uid}` | **204, no body**. **404** if that spool doesn't hold it. |
| `GET /api/v1/spool?tag=<uid>` | 0 or 1 spool. UID normalised (case, `:` and `-` ignored). **`allow_archived` defaults to false**: pass `true`, like today's lookup. |

Also new in 0.27: `POST /api/v1/tag/scan` (resolves a scan to a spool or
filament and broadcasts it to open browsers). Not needed for U29.

**Firmware #867** (merged 2026-11-04): `[spoolman] tag_store` is `card_uids`
(default) or `native`.
- Native on Spoolman older than 0.27: card lookups fail with an error, no fallback.
- The switch is **hidden** in firmware-config (open it with `?hidden`) "until the
  apps that read only `card_uids` support native tags". So SpoolPainter shipping
  this is what lets paxx12 show it.
- Migration to native: a UID on several spools stays and is reported; a UID
  already tagged on another spool is dropped from `card_uids` ("the tag is the
  newer link"). There's a hidden Retry action.

**Still one store (checked 2026-12-12, maintainer asked):**
- `spoollink.py` on `develop`: last change is #867 (2026-11-04). Nothing since.
- Latest release `v2.0.0-paxx12-24` (2026-10-25) is older than #867: `card_uids` only.
- Open SpoolLink PRs #729, #748, #967, #724: none reads both stores. #729 adds
  extra UID fields inside the `card_uids` store and says it keeps the
  `tag_store` split.
- **Maintainer's printer** (192.168.1.135, Moonraker `/server/config` and
  `/printer/info`): firmware `2.1.2-paxx12-develop-8d8af0d` (2026-11-21, has
  #867, SpoolLink unchanged since), **`tag_store: card_uids`**, Spoolman .188.

**Firmware migration code** (`spoollink_migrate.py`, `develop`, read 2026-12-12):
- `to_native`: links each `card_uids` entry as a tag, then clears it. If the UID
  is **already tagged on another spool**, Spoolman's 409 names that spool and
  the `card_uids` entry is **dropped**: the existing tag wins.
- `to_card_uids`: copies each tag into `card_uids`, unlinks the tag, and removes
  the UID from any other spool's `card_uids`: the tag wins again.
- **Re-checked 2026-12-12** (maintainer doubted the printer empties `card_uids`):
  `develop` file last changed in `3cf3351` (#867). The firmware-config setting
  stops Moonraker, runs the script, then sets `tag_store`. Its confirm text:
  "Every card_uids link is moved to a native tag and cleared from card_uids, so
  apps that only read card_uids stop finding those spools". Only these stay in
  `card_uids`: a UID listed on several spools, and a UID whose link failed.
- **Effect on §1**: while the printer is on `card_uids`, a tag moved on the
  printer leaves the app's native copy on the old spool. If the user then
  switches the printer to native, that stale copy wins and the printer loads the
  **old spool**. See D7.

**No released firmware has native tags yet**: the latest release
`v2.0.0-paxx12-24` (2026-10-25) is older than #867, so only `develop` builds
(like the maintainer's) have the setting, and it's hidden there.

**Reference app** (paxx12's SpoolLink apps, PR #18 merged 2026-11-18): a Tag
Storage setting, `card_uids` (default) or native; **one store only**, "so the app
shows what the printer resolves"; no migration in the app; no fallback on old
servers; a 409 held by a filament is shown as an error. It also found that
`?tag=` on 0.26.1 returns every spool and that `?tag=` hides archived spools
unless `allow_archived=true` (same as F4 and §2b).

**Spool Studio v3.1.3** (GeorgHo on #805, 2026-11-04): per-server modes
`card_uids` only / native only / Both (default, native wins). Picking a mode
doesn't migrate. Tested with the firmware's migration (20 links there and back).

**PR #20** (head `434931a`, rebased on `a7ea07b` 2026-11-30, MERGEABLE, still
stacked on PR #17): three modes (Both default, Native, Legacy); Both lookup is a
union of both stores; a background `card_uids` → native mirror runs on connect;
the 204 bug (F5). 1Rolf field-tested it on ~70 spools (2026-12-07, "everything
worked well").

**Test server**: the maintainer's Spoolman (192.168.1.188:7912) is **0.22.1**, so
it has no native tags. The install gate needs a 0.27 server (§4 S12).

---

## §3 Decisions

**D5 — store model: ANSWERED 2026-12-12** by the maintainer: write both, the
picked store wins, warn on a mismatch (§1). Not the A/B/C offered.
**D1, D2, D4**: settled by §1 (see "worked out from the rule").

### D6 — a tag found in only one store: ANSWERED 2026-12-12

Maintainer: "I dont see D6 being big issue, if they have old tags before the new
update they wont have any issues till the switch the store, and when they do
then we migrate all the tags, but i see situation where they switch store in
printer, then we show warning like last one."
- **Only in the picked store** (old tags, before any switch): use it, **no
  warning**. A missing native tag is normal until the app's store is switched,
  and D7 adds them then.
- **Only in the other store** (likely the printer was switched first, which
  clears `card_uids`): **the same warning as a mismatch**, saying the printer may
  have been switched and pointing to the store setting. The spool found in the
  other store is shown (**confirmed 2026-12-12**: "A is fine").

### D7 — switching the app's store: ANSWERED 2026-12-12 ("D7 a")

The printer's migration lets an existing native tag win (§2b), so stale native
copies would send the printer to the old spool. **When the app's pick changes,
line every tag up with the store it's leaving.** One confirm screen, then for
every tag: add a missing link, or move a different one, in the new store. UIDs
on several spools are skipped and listed. Archived spools included. The old
store isn't changed. Never deletes (same rule as D8). Re-running is safe. This
replaces the 2026-11-22 migration.
- The message says: **switch the app first, then the printer.**
- **Known limit**: if the printer is switched first, its migration has already
  chosen, and a stale native tag may have won. The D6 warning shows, but the
  line-up can't tell which spool was right. Raise with paxx12 on #805 (S15):
  apps that write both stores can leave stale tags, so the firmware's "the tag
  is the newer link" rule may not hold.

### D8 — fixing a mismatch: ANSWERED 2026-12-12

Maintainer first proposed "whenever we find discrepancy we match it to the
default store tag" (automatic). Told about two catches (a Read would write to
Spoolman, against [[UI-63]]; a wrong pick would undo the printer's moves), they
chose **"1": a Fix button, nothing changes until it's pressed.**
- Fix re-links the other store to the picked store's spool, through the
  existing move confirm.
- **Fix never deletes a link because the picked store has none.** It only adds a
  missing link or moves a different one. (Otherwise, after the printer's switch
  cleared `card_uids`, a Fix would wipe the native tags.)
- Fix only covers tags that get Read, so D7 is still needed.

### D3 — PR #20: ANSWERED 2026-12-12 — build fresh, close PR #20

Maintainer: "Yeah i agree, we close it saying i wanted to do it my way."
After D5-D8, only PR #20's plumbing fits (§4a): its lookup (union), modes,
Settings screen, in-repository move on 409 (no confirm), background mirror on
connect and most tests don't. It also carries PR #17's SpoolmanDB picker.
- **Build fresh on `v2`**, reusing §4a, with this trailer on the commit:
  `Co-authored-by: printing-enthusiast <356713658+printing-enthusiast@users.noreply.github.com>`
- **Close PR #20** with the §6 comment (maintainer's OK needed to post).
- **PR #17 stays open**, decided on its own (no unit yet).
- The 204 bug's origin: PR #20 (`705b8e6`, 2026-11-20) sends the unlink through
  `performHttp`, whose "empty body = ParseError" rule dates from U3 (`8c020f9`,
  2026-05-24) and was right then (no call returned an empty body). PR #20's fake
  returns `Response.success(Unit)`, so its tests miss it. Never told to the
  contributor (no comments or reviews from ni4223 on PR #20 as of 2026-12-12).

---

## §4 Steps (for §1 with D3 and D5-D8 as answered)

- [x] **S0** — Baseline: `testDebugUnitTest` green on `v2` (726 at `fac54c8`).
  Done 2026-12-12: 726 tests, 0 failures (code unchanged since `fac54c8`).
- [x] **S1** — Model: `Settings.trustedTagStore` = `CardUids` (default) |
  `Native`. Old settings payloads read back as `CardUids`.
- [x] **S2** — Version gate: parse `SpoolmanInfo.version`; native needs **0.27.0
  or newer**. Below that or unknown: `card_uids` only, and no native call is ever
  made (F4). Native picked on an old server: the §1 warning.
  **When to check** (maintainer asked 2026-12-12): today nothing in the app calls
  `GET /api/v1/info` (`testConnection()` is only used by tests). Add it to
  `refresh()` (`SpoolmanRepository.kt:392` `refreshIfStale`), which already runs
  at app start, on resume (`MainActivity.onResume`), on pull-to-refresh and
  after a URL change. Keep the version in memory for the session; native calls
  only when **this session's** check said 0.27+. An upgrade is picked up on the
  next refresh, no restart needed.
  **Built 2026-12-12**: `checkServerVersion()` runs at the start of `refresh()`
  and, if nothing has asked yet, before a tag lookup or write. A failed probe
  keeps the last answer; a URL change resets it. Leading `v` accepted.
- [x] **S3** — API: link (`POST .../tag`), unlink (`DELETE .../tag/{uid}`, empty
  body allowed on 204), lookup (`?tag=` with `allow_archived=true`, and reject a
  result with more than one spool), `tags` on the spool model, 409 body
  (`spool_id` or `filament_id`).
  **Changed 2026-12-12**: no `?tag=` lookup. Spoolman 0.27.1's spool model
  lists each spool's `tags` (`api/v1/models.py` `Spool.tags`), so the one
  spool-list call the app already makes reads both stores. F4 can't happen.
  Unlink: `performHttp(emptyBody = Unit)`, 404 counted as done.
- [x] **S4** — Writes on 0.27+: `appendCardUidToSpool` and `removeCardUidFromSpool`
  write both stores. Picked store fails: error. Other store fails: saved plus a
  warning.
- [x] **S5** — Lookup: `findSpoolsByCardUid` checks both and returns the picked
  store's answer, plus a mismatch or only-in-one flag (D6) for the UI. The flag
  must reach `ReadAndPairUseCase` before its `Ambiguous` branch (`:81`), so a
  mismatch never turns into the "which spool?" picker.
- [x] **S6** — Move-on-bind: holders come from **both** stores, so a move cleans
  both. A 409 with `spool_id` re-enters the existing confirm; with
  `filament_id`, an error.
  **Built 2026-12-12**: holders come from both stores (`findSpoolsByCardUid` =
  every holder). Every append runs after move-on-bind, which already unlinks
  the native holder, so a 409 naming a spool only happens if something changed
  in between: reported as an error naming the spool, not a second confirm.
  Filament holder: error "Unlink it there first".
- [x] **S7** — Warnings on the Read result: mismatch, and only-in-the-other-store
  (D6), both with the D8 Fix button through the move confirm. No warning when
  the tag is only in the picked store.
  **Built 2026-12-12**: a card under the "which spool?" block
  (`main-tag-store-warning`), cleared by the next Read, a manual pick or Clear.
  Fix = `FixTagStoresUseCase`: move-on-bind to the shown spool (confirm only if
  another spool holds it), then add the missing link. Native picked on an old
  server: a snackbar on each Read.
- [x] **S8** — No write on Read: check every Read path and pin it with a test.
- [x] **S9** — D7 line-up when the pick changes (either way): count, confirm, add
  or move links in the new store to match the old one, never delete, skip and
  list UIDs on several spools, archived included, re-run safe, then the "now
  switch the printer" message.
  **Built 2026-12-12**: `SwitchTagStoreUseCase` (plan, confirm, apply). The
  setting changes only if every write worked; otherwise the result lists the
  failures and the switch can be run again. Printer wording from
  firmware-config: "Spoolman Tag Storage", options "Card UIDs" / "Spoolman
  native tags".
- [x] **S10** — Settings UI (maintainer, 2026-12-12: "keep it hidden till we
  detect new spoolman with info at the end that app supports this new
  feature"): the store pick is **hidden** until the version check says 0.27+.
  On an older or unknown server, an info line at the end of the Spoolman
  settings instead (wording in §4b, "Info line"). Also shown whenever Native is already picked, so it
  can be switched back after a downgrade.
  Why hidden: on an old server the native endpoints don't exist, and `?tag=` is
  ignored and returns every spool (F4: all 138 at .188), so a lookup would match
  every spool and a move could try to take the tag off all of them.
- [x] **S11** — Tests:
  - unlink with a real 204 (`Response` with code 204 and a null body);
  - writes go to both stores; a failure in each store reports as §1 says;
  - mismatch: the picked store's spool is returned with the flag, for each pick,
    and no `Ambiguous`;
  - only in the picked store: no warning; only in the other store: warning (D6);
  - version gate: no native call below 0.27; `?tag=` returning many is rejected;
  - line-up (D7), both directions: add, move, never delete, duplicates listed,
    archived, re-run is a no-op;
  - a 409 held by a filament is an error;
  - a Read writes nothing;
  - non-vacuity: make lookup prefer the other store and confirm the mismatch
    tests fail.
  **Done 2026-12-12**: **793 tests, 0 failures** (67 new, in `TagLookupTest`,
  `SpoolmanVersionTest`, `SpoolTagUidsTest`, `SpoolmanRepositoryNativeTagsTest`,
  `TagStoresUseCasesTest`, `MainViewModelTagStoreTest`,
  `SettingsViewModelTagStoreTest`, `TagStoreSwitchTextTest`,
  `SettingsTagStoreTest`). The fake's unlink returns a real 204 with a null
  body. S8 is pinned by the three Read tests in `TagStoresUseCasesTest` (no
  PATCH, link or unlink in the call log). Non-vacuity: with `TagLookup.trusted`
  flipped to the other store, 12 tests failed; restored.
- [x] **S12** — Build matrix: `compileDebugKotlin`, `testDebugUnitTest`,
  `lintDebug`, `assembleDebug`.
  **Done 2026-12-12**: all four pass; lint 334 issues before and after, same
  ids, 0 errors.
- [x] **S12a** — Review fixes (self-review plus a fresh-agent review, 2026-12-13;
  maintainer: "fix whatever required").
  1. **Fix checks its result.** A pair counts a failed write in the
     non-trusted store as saved (snackbar only), and that store is what Fix
     fixes, so Fix said "Fixed" when it had only removed a link. Fix now reads
     the tag back and says Fixed only when both stores hold it on the shown
     spool and nowhere else; otherwise "Couldn't fix: Native tags has no link
     to #137. Press Fix to try again." and the warning stays.
  2. **Native picked + version unknown stops** (the `/info` check failed):
     lookup and writes return `VersionUnknownException` (a network error, so a
     Read falls back as offline) instead of quietly using card_uids only.
     card_uids picked + unknown: card_uids only, as on an old server.
  3. **Wording when the version is unknown**: Read snackbar "Couldn't check the
     Spoolman version, so this Read didn't use Spoolman. Try again." (not
     "need 0.27"); Settings info line with a URL saved: "Couldn't check your
     Spoolman's version yet."; caption with Native picked: "Couldn't check the
     Spoolman version. Reads and pairing wait until it can."
  4. **Fix busy state**: new `ActiveFlow.FixingTagStores`; Fix, Read and
     Write wait; the card shows "Fixing…" (not the "tap a tag" overlay).
  5. **One cache refresh per write**, not one per store.
  6. **D6 on several spools**: tag only in the other store, on several spools
     there: the "which spool?" picker plus `OnlyInOtherStoreSeveral` ("These
     spools have this tag only in card_uids. Your Tag storage setting is
     Native tags."), no Fix button (no one spool).
  7. Test for a manual pick dropping the warning (the old test name claimed it).
  8. Removal notice: "Done. Couldn't take it off #44 in Native tags: …";
     add notice: "Saved. Couldn't add it in Native tags: …".
  **Done 2026-12-13**: 807 tests, 0 failures (14 new). Non-vacuity: Fix
  without the read-back and the unknown-version fallback restored made 4 tests
  fail; restored (diff clean). Lint 334, same issues, 0 errors. Debug APK built.
  Not changed: the 1000-spool list cap (pre-existing; now also caps the
  line-up); leaving Settings mid line-up drops the result dialog (re-run safe).
- [x] **S12b** — Plain wording and its own card (device test 2026-12-13;
  maintainer: "Tag storage" confusing, "you are over complicating"; approved
  the card below with "ok").
  1. Settings: the setting is its own card (style of "Support the project"),
     still under "Refresh spool list". Always shown:
     ```
     Link tags to spools with:
     (o) card_uids
     ( ) Spoolman tags (0.27+)
     Use the same as your printer.
     ```
     On a server older than 0.27 (or version not known) "Spoolman tags" is
     greyed out and the last line gives the reason: "Spoolman tags need
     Spoolman 0.27 or newer. You're on 0.22.1." Replaces the separate info line.
     **"Always shown" undone 2026-12-14** (maintainer: "earlier design was to
     not show this till new version is there", then "ok"): S10's rule is back.
     0.27+ = the card; older or not reachable = only the S10 info line
     (option B, §4b, no version since 2026-12-14) with the info icon, in the card's spot; native tags
     picked or a switch under way = the card; nothing while the first
     version check after open or a URL save is out (`tagStoreCardMode`).
     Renamed 2026-12-14 (maintainer: the title made no sense): title
     "Spoolman tag storage", help line "Where Spoolman saves your tag UIDs.
     Pick the same as your printer." Options are "Card UIDs" / "Spoolman
     native tags" since the later rename.
  2. "Native tags" is "Spoolman tags" everywhere (store label, messages);
     no "Tag storage", "(default)" or "stores" in any message. Main screen:
     "You picked card_uids in Settings." instead of "Your Tag storage setting
     is card_uids."; Fixed: "This tag is on #137 in card_uids and Spoolman
     tags."; switch done: "Now using Spoolman tags" / "Not switched".
  3. Tests updated to the new words; full unit tests, lint, debug APK.
  **Done 2026-12-13**: 808 tests, 0 failures (the two info-line tests became
  three caption/label tests). Lint: same issues as before, 0 errors. Debug APK
  built and installed. Kept "Spoolman Tag Storage" only where the switch
  dialogs name the printer's own firmware-config setting.
  **Follow-up 2026-12-13** (maintainer: "why we need this? (0.27+)", then
  asked for the official names): Spoolman 0.27.1's own page calls them
  "Tags" ("Link a tag", "Tag UID"); the printer's options are "Card UIDs" and
  "Spoolman native tags". The app now uses the printer's two names everywhere
  (option labels and messages), no "(0.27+)"; the greyed-out reason line
  stays. 808 tests, 0 failures; lint unchanged; installed.
- [x] **S12c** — **Replaced by S12e** (one list, no box; marked 2026-12-14). The Read's mismatch box, short and in the app's style
  (device test 2026-12-13; maintainer: message confusing, colour and size
  unlike the app; "just say id don't match, do you want to match your
  default store id"). Supersedes the §4b warning texts and S12b item 2's
  main-screen lines.
  1. Box copies "Multiple spools claim UID" (errorContainer, titleSmall +
     bodySmall, 12dp padding, spacing 4). Title "Tag IDs don't match".
     Line (approved "yes"): "Match them to your default, Card UIDs?" (the
     Settings choice); only in the other list: "Your default, X, doesn't have
     this tag. Match them?"; several there: "Your default, X, doesn't have
     this tag. Pick a spool from the dropdown." (no button). No spool numbers.
  2. Button "Match" (text button, box text colour), "Matching…" while it runs;
     snackbar "Tag IDs match now." / "Couldn't match: … Press Match to try again."
  3. Match doesn't open the "Move it" sheet (pressing Match is the yes):
     `MoveOnBindUseCase.moveWithoutAsking`, default = `invoke`; the impl skips
     the confirmer. Write/pair still ask.
  4. Tests updated; full unit tests, lint, debug APK; device check.
  **Changed by S12d**: the two "only in the other list" lines are gone.
- [x] **S12d** — **Item 1 kept, items 2-4 replaced by S12e** (marked 2026-12-14). A Read searches the default store only (2026-12-13;
  maintainer: "whole point of adding natvive tags was ability to serach
  usinhg that", "we use whatever store is selected by user ... We dont care
  what other store value is what spool that is, we dont even do other store
  call", "search is based on store type"). Undoes the S3 change "no `?tag=`
  lookup" for Reads.
  1. Spoolman native tags: `GET /api/v1/spool?tag=<uid>&allow_archived=true`
     (`SpoolmanApi.findSpoolsByTag`). More than one spool back = error (F4).
     Card UIDs, or a server older than 0.27: the spool list, matched on
     card_uids (an extra field, no tag search for it).
     `SpoolmanRepository.searchTag`, used by `ReadAndPairUseCase`.
  2. One spool found: if it doesn't also hold the tag in the other store,
     the box "Tag IDs don't match / Match them to your default, X? [Match]".
     The spool shown is always the default store's. Which spool the other
     store points at isn't looked up. `TagSearch.resolve`;
     `TagStoreWarning` is now one case (trusted store + spool shown).
  3. Changes from before: a tag only in the other store finds nothing (was:
     shown with a warning, D6 = A); a spool with the tag in the default store
     only now gets the box (was: no warning, D6); several spools in the
     default store = the picker, no box.
  4. Unchanged: Match and writes still read both stores (`lookupTag`), since
     they must move the other store's link off another spool.
  5. Tests 806, 0 failures; lint 334 before and after, 0 new; debug APK
     built 2026-12-13 20:06, not installed (maintainer: "dont install").
     Device check needs the test Spoolman at .180, which refused connections
     at 13:25Z (host pings).
- [x] **S12e** — **One list only; switching migrates** (2026-12-13, planned;
  **built 2026-12-13 evening**, see "Done" at the end of this step). Maintainer: "so our code
  should be in way that we cab depricate crda_uid in future", "i am thinking i
  just want to use only one list and on switch we migrate all to new store",
  then "ok, just add to plan", "also we do not create UID tag in the spoolman
  when we switch to native". **Reverses** §1 "write both", D6, D8, S7, the
  two-store parts of S4-S6, the S12c box and S12d items 2-4. Keeps the S12d
  search (item 1). Same idea as the firmware (F1: one store at a time; F2: its
  switch moves links; F3: its author dropped two-store sync).
  1. **Read**: search the selected list only (S12d `searchTag`, unchanged):
     Spoolman native tags = `?tag=`; Card UIDs (or Spoolman below 0.27) = the
     spool list matched on card_uids. **No check of the other list, no box.**
  2. **Write** (pair, "Re-pair this tag…" move, vendor UID pair, second tag,
     create-and-pair): writes the selected list only. The old holder comes
     from the same search as a Read (`searchTag`), so "Re-pair this tag to the
     selected spool?" names only the selected list's old spool. Drop the
     two-store loop in `SpoolmanRepository.writeTag`, the `tagStoreNotices`
     "Couldn't add it in …" snackbar, and `lookupTag`/`TagLookup` once nothing
     uses them.
  3. **Switch** (Settings, S9/D7 `SwitchTagStoreUseCase`): unchanged. Copies
     every tag from the old list into the new one (add, or move off another
     spool), after one confirm. **Leaves the old list alone** (maintainer "ok"
     to "No (my recommendation)" 2026-12-13): the printer's own switch clears
     it (F2), and clearing it first would leave a printer still on the old
     list with no links. Message stays: switch the app first, then the printer.
  4. **Card UIDs field** ("UID tag" = the `card_uids` extra field, "Card
     UIDs" in Spoolman's UI): **don't create it while Spoolman native tags is
     selected**. Today `ensureExtraFieldsRegistered` creates it on every
     connect (URL bind, `SpoolmanRepository` ~line 100). Keep creating the
     filament variant field. When Card UIDs is selected, or when switching
     back to it, create it as now (`executeWithExtraFieldsBootstrap` already
     creates it on the first write's 400 "Unknown extra field"; or create it
     before the switch line-up). PR #20 did the same in its native-only mode.
  5. **Remove**: `TagStoreWarning`, `TagResolution.warning`, the other-list
     check in `TagSearch.resolve`, `TagStoreWarningBlock`, `FixTagStoresUseCase`,
     `ActiveFlow.FixingTagStores`, `MoveOnBindUseCase.moveWithoutAsking` (only
     Match uses it), the Match texts in `TagStoreWarningText`. Keep
     `NATIVE_UNAVAILABLE` / `VERSION_UNKNOWN` (used by
     `noteNativeTagsUnavailable`); move them if the file goes.
  6. **Form tag ID and tag count**: from the selected list
     (`FormMapping.FromCardUidsOrClear` and `pairedTagCount` use
     `SpoolTagUids.all`, card_uids first, today).
  7. **Names**: `appendCardUidToSpool` / `removeCardUidFromSpool` /
     `findSpoolsByCardUid` handle the selected list, so rename them (for
     example `linkTag` / `unlinkTag` / `findTagHolders`).
  8. **Dropping Card UIDs later** = remove the Card UIDs option once users have
     switched; Spoolman below 0.27 still needs it.
  9. **Watch for**: the app and the printer must use the same list, or the
     printer won't find tags paired in the app ("Use the same as your
     printer." stays in Settings).
  10. **Tests**: Write on native = only `/tag` calls, no card_uids PATCH; on
      Card UIDs = only PATCH, no `/tag`; connect on native = no
      `postField:spool/card_uids`; switch native→Card UIDs creates the field
      and lines up; no box on any Read. Rework `TagLookupTest`,
      `TagStoresUseCasesTest`, `MainViewModelTagStoreTest`,
      `FakeSpoolmanRepository`. Then full unit tests, lint (baseline 334),
      debug APK, device check. Update S14 docs to match.
  **Compared with PR #20** (`434931a`, read 2026-12-13): its "Native only"
  mode is close to this (lookup `?tag=` only, writes native only, no
  card_uids field). Differences: PR #20 defaults to "Both" (union lookup,
  card_uids written first, native best-effort); its mirror copies card_uids →
  native on every connect and on mode change, one direction only, and skips a
  tag already on another spool; switching to Legacy copies nothing back; no
  F4 guard. Here: two lists, pick one, no Both; the switch runs once with a
  confirm, both directions, and moves a tag off another spool.
  **State when planned**: working tree holds S1-S12d uncommitted, 806 tests
  green, debug APK built and not installed; test Spoolman .180:7912 refusing
  connections.
  **Done 2026-12-13 (evening)**: items 1-7 and 10 built; 8-9 need no code.
  - Read and move-on-bind both use `findTagHolders` (the list in use only);
    pair, move, vendor pair, second tag and create-and-pair write it through
    `linkTagToSpool` / `unlinkTagFromSpool` (renamed from
    `appendCardUidToSpool` / `removeCardUidFromSpool` / `findSpoolsByCardUid`).
    Gone: `lookupTag`, `searchTag`, `TagLookup`, `TagSearch`, `TagResolution`,
    `TagStoreWarning`, the two-list write loop, `tagStoreNotices`,
    `FixTagStoresUseCase`, `ActiveFlow.FixingTagStores`, `moveWithoutAsking`,
    `TagStoreWarningBlock`, the Match texts. `ReadAndPairUseCase`,
    `ReadAndPairResult`, `MoveOnBindUseCase(Impl)` and `MainUiState` are back to
    `fac54c8` apart from the renames.
  - Card UIDs field: not made on connect while Spoolman native tags is picked
    (`ensureExtraFieldsRegistered(includeCardUids)`, default = Card UIDs
    picked); the variant field still is. New `ensureCardUidsField()`: the
    switch to Card UIDs makes the field first, even with nothing to copy; if
    that fails, "Not switched" with "Card UIDs field: …". A card_uids write
    that hits "Unknown extra field" still makes it (needed when native is
    picked on a server below 0.27, which falls back to Card UIDs as before).
  - Form tag ID (picked spool) and the end-of-pairing tag count come from the
    list in use (`tagStoreShown()`: no server call; native picked on a server
    below 0.27 = Card UIDs, as the Read). `FromCardUidsOrClear` renamed
    `FromSpoolTagsOrClear`; `SpoolTagUids.all` removed.
  - Card UIDs picked: a Read or write no longer waits on `/info` first (only
    native needs the version). Native picked: unchanged (asks first, stops on
    an unknown version).
  - Kept: switch wording (it already says "added or moved in X to match Y");
    the old-server and unknown-version Read snackbars (now
    `TagStoreNoticeText`); the Settings field name `trustedTagStore` (renaming
    it would drop saved settings). `TagLookup.kt` is now `TagStoreNames.kt`
    (`label`, `other()`).
  - Tests: **799, 0 failures** (806 before: Fix, box and two-list tests
    removed; one-list Read/move/write tests, field tests and form tests
    added). Non-vacuity: list in use forced to Card UIDs = 13 fail; field
    always made + switch not making it = 4 fail; both restored. Lint 334,
    0 errors (same as before). Debug APK built 20:41 local, **not installed**.
  **Version check moved to Settings, 2026-12-13 (later the same evening)**,
  maintainer: "make this version check change". Supersedes the fallback and
  "asks first" lines above.
  - `/info` only when Settings opens, after each URL save (Settings watches
    `boundUrl`), and in the switch. `refresh()` no longer checks, so app start,
    return to the app, Read press, pull-to-refresh and the refresh after a write
    don't either.
  - Reads and Writes use the picked list, no version check (`tagStoreInUse()`
    = the setting). Gone: `tagStoreShown()`, the Card UIDs fallback,
    `VersionUnknown` on Reads/Writes, both Read snackbars (`TagStoreNoticeText`).
  - Native picked, server below 0.27: Read = "Spoolman's tag search returned N
    spools for one tag. Spoolman native tags need Spoolman 0.27 or newer.
    Select Card UIDs in Settings."; a one-spool old server counts no holder (a
    spool counts only if it lists the tag); a pair's 404 on the tag route =
    "Spoolman native tags need Spoolman 0.27 or newer. Select Card UIDs in
    Settings.", nothing written. Settings caption ends "Select Card UIDs."
    (was "Using Card UIDs."); not known yet = "Couldn't check your Spoolman
    version yet." Switching back to Card UIDs on an old server still works.
  - Tests **800, 0 failures**. Non-vacuity: refresh checking again, filter
    removed, 404 wording removed, Settings checking only once = 7 fail; all
    restored. Lint 334, 0 errors. Debug APK built 21:00 local, **not installed**.
  - S13 adds: with native picked, no `GET /info` in the log on Read, Write,
    pull-to-refresh or return to the app; one on Settings open and URL save.
- [ ] **S13** — Install gate against a **Spoolman 0.27** server (not the 0.22.1
  one at .188, which holds the real data). **No Docker, Colima or Podman on this
  Mac** (checked 2026-12-12). Options to pick then: install Colima and run
  `ghcr.io/donkie/spoolman:0.27.1`, or run 0.27.1 from its release with Python.
  It has to be reachable from the phone, so follow the builder-security skill
  when setting it up. Then the U1 at .135 (`develop` firmware): first on
  `card_uids`, then switch the app, then the printer (D7 order), on a copy of
  test data, never on .188.
  **Old Spoolman, 2026-12-13** (maintainer allowed .188 for the old-server
  tests after a read-only backup to `~/SpoolmanBackups/`): Settings info line
  shown, no Tag storage choice; Read of a paired tag fine; spare sticker
  `041EB693DA2A81` paired to #147, then moved to #142 through "Move it": #147
  back to its backup value, #142 gained the sticker. Log: card_uids PATCHes
  only, no `/tag` call, `GET /info` on each refresh, one refresh per write.
  Maintainer: the info line was hard to find, so it now has an info icon and
  a "Tag storage" label (main screen "Vendor tag" style); 807 tests green,
  reinstalled.
  **0.27 round on the one-list build, 2026-12-13 (late evening)**, test Spoolman
  .180 (0.27.1), phone moto g stylus 2025, snapshot
  `~/SpoolmanBackups/180-spools-before-s13-20261213-2110.json`. All passed:
  - Version calls: none on app start, return to the app, Read, Write or the
    refresh after a write; one per Settings open (after the fix below); one
    for the switch plan.
  - Card UIDs picked: Read of 53B12A83520001 showed #2 from card_uids (spool
    list only, no `?tag=`).
  - Switch to native: dialog "126 tags will be added or moved…", matching
    the snapshot (127 tags, 1 already matching, 0 skipped); 126 POST, 1
    DELETE, no PATCH; afterwards native = card_uids for all 127, card_uids
    unchanged.
  - Native picked: Read of 53322283520001 showed #143 via `?tag=` only.
    Writes: 53322283520001 to #147 (move from #143), 042AB693DA2A81 to #148
    (move from #143), 0429B693DA2A81 as a second tag on #148: DELETE/POST only,
    no card_uids PATCH. Normal sticker writes took about 0.5 s plus the user's
    answer; 53322283520001 (0x53 chip) took 2.2 s longer because its NDEF write
    fails (IOException); it was linked anyway (existing behaviour, not
    changed).
  - Switch back to Card UIDs (maintainer, on the phone): card_uids field
    checked first, 5 PATCHes on #143, #147, #148; afterwards card_uids =
    native for all 128 tags.
  - Found and fixed: SettingsViewModel lives as long as the activity, so its
    `init` check ran on the first Settings open only (Spoolman down then =
    native greyed out until restart). Now `SettingsScreen` calls `onShown()`
    on every open; 800 tests, reinstalled, two opens = two checks.
  - Phone NFC stopped detecting tags from about 21:31 until the maintainer
    switched NFC off and on (adb can't toggle NFC on this phone).
  - Not done (maintainer: "dont know about other test"): the printer round
    on the U1 (.135), and native picked on an old server on the phone (the
    error texts are covered by unit tests only).
- [x] **S14** — Docs: release notes, README, What's new, UI-71 state, `aidlc-state.md`.
  Done 2026-12-14 for **2.5.0 (120)** (maintainer picked the version and "Ship,
  with a warning"): `operations/v2.5.0-release-notes.md`, README "What's new in
  v2.5.0", UI-71 state, and a switch-dialog line when switching to native tags:
  "Only switch if your printer uses Spoolman native tags too. Otherwise it
  won't find tags you pair from now on." In-app What's new sheet left alone (it
  would advertise native tags before the U1 firmware shows its setting).
- [x] **S15** — GitHub (approval needed): PR #20 (D3), #19, and #805 so paxx12
  can show the firmware switch.
  **#805 done 2026-12-14**: reply posted (new SpoolPainter row for the apps
  table, ask to show Spoolman Tag Storage), comment 7691190356. **PR #20 closed
  and #19 answered and closed (completed) 2026-12-14**, with drafts rewritten for
  the shipped one-list design. PR #17 stays open.

## §4a What to take from PR #20 (commit `705b8e6`)

Fetch: `git fetch origin pull/20/head:pr-20`, then
`git show 705b8e6 -- <path>`. Take these pieces, check each against §2b:

| Piece | File in PR #20 | Note |
|---|---|---|
| `linkTag`, `unlinkTag`, `tag` query param on `listSpools` | `SpoolmanApi.kt` | Unlink needs the 204 fix in `performHttp` (or its own helper) |
| `SpoolmanTag`, `TagConflictBody`, `parseTagConflict` | `SpoolmanModels.kt` | 409 body has `spool_id` or `filament_id` |
| `supportsNativeTags()`, `parseLeadingDottedInts` | `SpoolmanModels.kt` | 0.27.0+; tests in `SupportsNativeTagsTest.kt` |
| Unlink 404 "has no tag" counted as done | `SpoolmanRepository.kt` `removeTagNative` | Spoolman's wording: "Spool N has no tag with UID X." |
| Fake API tag support | `FakeSpoolmanApi.kt` | **Fix**: unlink must return a 204 with a null body |
| Tests worth keeping | `SupportsNativeTagsTest.kt`, `TagConflictBodyTest.kt`, `FakeSpoolmanApiTagTest.kt` | Re-point at the new code |

Don't take: `TagStorageMode`, the union lookup, `resolveTagConflict` (moves
without the confirm), the legacy→native mirror and `TagSyncState`, the Settings
section, `PairedTagUids.kt`, or the PR #17 commits (`289151c`, `f9aa4b4`,
`13e84f6`, `434931a`) and `.run/` config (`3729ebe`).

Missing in PR #20, needed here: native lookup has no guard against an old
server returning every spool (F4); add the "more than one = error" check (S3).

## §4b UI text drafts (wording to confirm while building)

- **Setting**: "Tag storage: card_uids (default) / Native tags. Pick the same as
  the printer's Spoolman Tag Storage setting." Native only listed on 0.27+.
- **Mismatch** (Read): "This tag is on two spools: #137 in card_uids and #44 in
  Native tags. Showing #137 (your Tag storage setting)." Button: **Fix**.
- **Only in the other store** (Read): "This tag is only in Native tags (#137).
  Your Tag storage setting is card_uids. If you switched the printer, switch
  this setting too." Button: **Fix**.
- **Fix confirm**: reuse the move confirm, e.g. "Link this tag to #137 in Native
  tags too? It comes off #44."
- **Switch confirm** (D7): "Switch to Native tags? N tags will be added or moved
  in Native tags to match card_uids. M tags are on more than one spool and will
  be skipped (listed after). Switch the app first, then the printer
  (firmware-config → Spoolman Tag Storage)."
- **Info line** (Spoolman settings, server older than 0.27). **Chosen 2026-12-12
  (option B)**: "SpoolPainter now supports Spoolman native tags. Update
  Spoolman to 0.27 or newer to try it. (You're on 0.22.1.)" Version unknown
  (server not reached): drop the "(You're on …)" part.
- **Old server, Native picked**: "Native tags need Spoolman 0.27 or newer. Using
  card_uids. Change Tag storage in Settings."
- Partial write: "Saved. Couldn't update Native tags: <reason>." (other store
  failed); picked store failed is the normal error.

## §5 Release

No version decided. Next after 2.4.3 / 119, so versionCode **120 or higher**.

## §6 GitHub drafts (NOT posted; maintainer's OK needed at the time)

**PR #20 — close** (maintainer: "we close it saying i wanted to do it my way"):

> Thanks a lot for this, and for keeping it rebased. 1Rolf's ~70-spool test
> round was really useful too. I've decided to build native tag support my own
> way, so I'm closing this one. The app will keep writing both stores, let the
> user pick which one it trusts (to match the printer), warn with a Fix button
> when they disagree, and only migrate when the user switches. I'll reuse some
> of your API pieces and credit you as co-author.
>
> One thing worth knowing: Spoolman's `DELETE /api/v1/spool/{id}/tag/{uid}`
> returns 204 with no body, and `performHttp` treats an empty body as a
> `ParseError`, so unlink and move here report a failure. The fake returns a
> body, so the tests don't catch it.
>
> #17 is separate and stays open. I'd be glad if you'd test the new build when
> it's up.

**#19 (sibaar)** — when U29 ships: thanks; how the store setting works; it
replaces PR #20.
**#805 (paxx12)** — when U29 ships: SpoolPainter supports native tags (can show
the firmware switch, and the apps table); SpoolPainter writes both stores, so
the migration's "the tag is the newer link" rule may pick a stale tag if the
printer is switched before the app (D7 known limit). Also: the firmware's
Spoolman Tag Storage setting is `hidden: true` in `settings.yaml` ("Hidden until
the apps that read only card_uids support native tags"); the app's switch text
points users to it, so ask paxx12 to un-hide it when U29 ships (review
2026-12-13; maintainer kept the app text).
