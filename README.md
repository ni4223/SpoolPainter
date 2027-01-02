# SpoolPainter


Android app for managing 3D printer filament spools via NFC tags. Reads / writes filament metadata in [OpenSpool](https://openspool.io/) format and syncs with a self-hosted [Spoolman](https://github.com/Donkie/Spoolman) inventory.

`v2.6.1` · `applicationId` `com.spoolpainter.app` · `minSdk 29` (Android 10+) · `targetSdk 36`

### [Get it on Google Play](https://play.google.com/store/apps/details?id=com.spoolpainter.app)

Two ways to install, both on the Play Store:

- **[Stable](https://play.google.com/store/apps/details?id=com.spoolpainter.app)** — the production release, recommended for most people.
- **[Open testing (beta)](https://play.google.com/apps/testing/com.spoolpainter.app)** — an opt-in track where new features land first, a few days before they reach the stable release, so you can try them early and send feedback.

## What it is

SpoolPainter is for 3D printing hobbyists who:

- run a Spoolman server on their LAN to track filament inventory, and
- want OpenSpool-compatible NFC tags stuck on their spools so other tools (printer firmware, scripts) can read material / brand / colour / temperatures off the tag.

It is a single-user, sideloadable Android app. No accounts, no cloud, no analytics. The Spoolman URL you configure is the only network destination the app talks to.

## Screenshots

| Main screen | Spool picker + search | Form + filament metadata |
|---|---|---|
| ![Main screen with paired spool](screenshots/01-main.png) | ![Spool picker open with search box and colour swatches](screenshots/02-spool-dropdown.png) | ![Form with metadata expander](screenshots/03-form-expanded.png) |

| Pair another tag | Settings | Vendor key field |
|---|---|---|
| ![Pair another tag sheet](screenshots/04-pair-another.png) | ![Settings screen with Vendor tag support section](screenshots/05-settings.png) | ![Vendor tag support — per-vendor setup](screenshots/05b-settings-key-field.png) |

| Move-on-bind | Vendor tag chip | Vendor tag prefilled |
|---|---|---|
| ![Move-on-bind confirm](screenshots/06-move-on-bind.png) | ![Vendor tag classification](screenshots/07-vendor-chip.png) | ![Vendor tag prefilled](screenshots/08-vendor-read.png) |

| Weight: Remaining / Measured | Scan color with the camera |
|---|---|
| ![Weight radio with Measured selected](screenshots/09-weight-radio.png) | ![Camera color sampler over a spool](screenshots/10-camera-color.png) |

| Type to search the pickers |
|---|
| ![Spool picker filtered live by a typed query](screenshots/11-search.png) |

## What's new in v2.6.1

- **No more flicker when saving.** The form no longer greys out for a moment on every save.
- Includes the empty spool weight fix from 2.5.2, and Location and Archive from 2.6.0 (below).

## What's new in v2.6.0

- **Location.** See and change where a spool is stored, under **Filament metadata**. Pick a location you already use, or **Other** to type a new one. It also works for new spools. An empty field changes nothing in Spoolman.
- **Archive a spool.** The **Archive** button at the end of **Filament metadata** hides a spool you've finished, after a confirmation. To unarchive it, go to Spoolman.
- **Saving is safer.** The form is locked for the moment a save takes, so a change made then can't be lost or end up on another spool.
- **Changing the Spoolman address** in Settings clears the selected spool, so you can't edit the wrong one on the new server.

Thanks to lodged78 for the location idea and the first version (PR #27).

## What's new in v2.5.2

- **Fixed the empty spool weight.** When you open a spool, the app now shows that spool's own empty weight instead of the filament's default, so **Measured** works out the right amount of filament left. If a remaining weight was saved with the wrong empty weight, weigh that spool again.

Thanks to lodged78 for the report and the fix (issue #25, PR #26).

## What's new in v2.5.1

- **New logo on the main screen.** A redrawn spool whose filament and NFC waves take the color of the filament you pick, on both the dark and light themes.
- **Fixed a crash** when a Spoolman server sends a spool without a filament. The app now skips that spool.

## What's new in v2.5.0

- **Spoolman native tags.** Spoolman 0.27 can link NFC tags to spools itself. In **Settings → Spoolman tag storage**, pick **Card UIDs** (the `card_uids` spool field, as before, and still the default) or **Spoolman native tags**. Read and Write use the one you pick. Switching copies every tag into the new list after one confirm.
- **Only switch if your printer does too.** The printer has to read the same list, or it won't find tags you pair after the switch. The Snapmaker U1 extended firmware has this setting (firmware-config → Spoolman Tag Storage), but doesn't show it yet, so keep Card UIDs until it does.
- On Spoolman older than 0.27, Settings shows a short note instead of the choice.
- **Blank NTAG stickers that were never formatted are treated as blank** instead of being refused as vendor tags (the 2.4.3 known issue).

Thanks to printing-enthusiast: parts of the Spoolman tag code come from their PR #20.

## What's new in v2.4.3

- **Read and Write no longer stay greyed out after a read or write fails.** Previously some failures left both buttons disabled until you restarted the app.
- **A slow tag write is no longer cut off.** The 15-second wait now only covers waiting for your tap; the write itself gets its own time, so a slow write no longer ends with the tag written but Spoolman not updated.
- **Read right after a Write waits for a tap.** It used to reuse the tag you had just written and could call it blank.
- **A vendor tag you said no to is forgotten.** After you press Cancel on "Move it", the Write button no longer turns into Map tag and offers the same move again without a tap. The ✕ on the Spool field also forgets a read vendor tag.
- **"Linking tag to spool" can be cancelled** with the Write button.

Thanks to printing-enthusiast for the NFC fixes (#21, #22).

## What's new in v2.4.2

- **Transparent Spoolman colours show correctly.** A colour with transparency below 100% in Spoolman now shows its real colour, and saving no longer overwrites it or drops the transparency.
- **Weight edits on an existing spool save (#12).** Save is no longer greyed out for filaments without a temperature or colour, remaining weight above the starting weight saves exactly, and Save says "No changes" when nothing changed.
- **Newer Snapmaker tags read (#10).** All of Snapmaker's current material and type codes, including Starlight and Aero (sub types 9-16 by studiofuga, #13). An unknown code still reads.
- **Installs on devices without NFC.** Read and Write say the device has no NFC; editing spools in Spoolman still works.

## What's new in v2.4.1

- **The brand you pick is the brand that gets written.** If you type a brand under **Other**, that exact spelling now goes onto the tag and into Spoolman. Previously the app quietly swapped in its own capitalisation when it recognised the name, so a typed "Jayo" was written as "JAYO" while the form still showed "Jayo". The Brand list also shows the spelling from your own Spoolman server rather than the built-in one, so a vendor you created as "Tecbears" is now pickable instead of being hidden behind "TECBEARS". Filaments you already saved keep their current names, only new ones use the corrected spelling.
- **A Clear button in the top left.** One tap empties the form. It greys out when there is nothing to clear, so the button only ever does something. This replaces the **Clear all** row that v2.4 put in the `⋮` menu.
- **The `⋮` icon opens Settings directly.** With Clear all moved to its own button, the menu held a single row, so the popup was a tap in the way of the only thing behind it.
- **Writing a tag without Spoolman shows the prompt again.** With no Spoolman URL configured, tapping Write armed the tag reader but showed no "Tap a tag to write" message and no animation, so it looked like nothing had happened.

## What's new in v2.4

- **Reuse a filament as a template.** Clearing the Filament picker with the X no longer wipes the form. It only unlinks, so every value stays: brand, material, weights, density, temperatures. Pick the closest filament you already have, tap the X, change the colour, and save it as a new one. Adding a batch of near-identical spools no longer means retyping the same fields. To reset everything there is a new **Clear all** in the `⋮` menu.
- **Matching filaments float as you fill the form.** Once you pick a brand, opening the Filament picker floats the closest matches to the top, best first, using brand, material, colour, and variant. Previously this only happened after a tag read. Nothing is auto-selected and the reorder happens only when you open the picker.
- **Search matches brand and material together.** Typing `3dhojor petg` now finds it. Each word is matched independently, so brand plus material works regardless of word order. Before this, a two-word query only worked when a single field happened to contain both words, which made near-identical searches behave differently for no visible reason.
- **The selected spool follows Spoolman again.** Pull to refresh, or return to the app, and a selected spool re-reads its values from the server, so a spool your printer is actively consuming shows its current remaining weight. Edits you have made in the form are never clobbered by a refresh.
- **Duplicate brands merged.** A brand stored on the server with stray whitespace showed up as a second, identical-looking row in the Brand list. Those now collapse into one.
- **Dots allowed in Variant.** Labels like "PLA 2.0" are no longer trimmed.

## What's new in v2.3

- **Type to search the pickers.** The Spool and Filament pickers now have a search box at the top. Start typing to filter the list by material, brand, colour, name, or Spoolman ID instead of scrolling a long inventory. Material / Brand / Colour pickers stay scroll-only (those lists are short).
- **Closest-match suggestions on tag read.** When you read a tag that is not yet paired (a vendor tag, or an OpenSpool tag with no matching UID), the closest-matching filaments float to the top of the pickers, best match first, so you can confirm a link in one tap. Matching considers material, brand, colour, and variant (colour is graded by closeness; variant is a lighter tie-breaker). Selecting a filament also floats its own spools in the Spool picker. Nothing is auto-selected, the reorder happens only when you open a picker.
- **Longer variant names.** The Variant field accepts more characters and allows spaces, hyphens, `+`, and `( )`, so labels like "PLA (Matte)", "PLA+", and "Silk-Rainbow" are no longer trimmed.

## What's new in v2.2

- **Scan a color with the camera.** In the Color picker, tap **Scan color** to open a live camera view with a center reticle and a live hex readout. Point it at a spool and the app samples the color under the reticle into the Color field. It's an approximate starting point you can fine-tune in the Color Wheel, not an exact match (lighting and white balance shift raw camera pixels). Adds the `CAMERA` permission; the camera is optional (the feature is a convenience, NFC stays the core).

## What's new in v2.1

- **Vendor tag read — six brands.** Bambu Lab, Snapmaker, QIDI, Anycubic, Elegoo, and Creality tags decode and prefill the form just like OpenSpool tags. Snapmaker / QIDI / Anycubic / Elegoo work out of the box. Bambu Lab and Creality need a one-time per-brand setup in Settings → **Vendor tag support**, which lists every supported brand with a status glyph showing whether SpoolPainter can read it. Pairing runs the standard Map-tag flow (UID-only, no write back to the chip). QIDI / Anycubic / Elegoo / Creality decode logic is ported from [OpenRFID](https://github.com/suchmememanyskill/OpenRFID) under GPL-3.0; see NOTICE for the upstream commit pin.
- **Tester feedback for tag reads.** Settings → **Report a tag issue** opens a short report form with the most recent NFC scan (chip type, UID, parse outcome — no personal data) pre-filled, so you can tell us about a vendor tag we don't yet support without retyping anything.
- **Save and Write are separate buttons.** Save commits the form to Spoolman (no NFC). Write does the tag pairing in a second tap. Either button flips to a full-width Cancel during its own tag-waiting flow.
- **Radio weight picker.** Remaining and Measured are now mutually-exclusive options on a segmented row. The active method's input field renders below; the inactive one is hidden. No more silent keystroke loss when the form was missing an empty-spool weight.
- **Edit more on existing spools.** Color, density, filament weight, temperatures, and per-spool price are now editable on the existing-spool path; Save patches the underlying filament record. Material and brand stay locked (changing those means you picked the wrong filament — pick a different one instead).
- **22-currency dropdown** in Settings (was 3 segmented options).

## What v2.0 does

- **Read NFC tags** — tap a tag to read the OpenSpool payload and prefill the form. Tags that are not OpenSpool (vendor or non-NDEF) are surfaced as such, not silently rejected. A vendor-tag chip appears with action-oriented copy ("Pick a spool or fill the form, then tap Save to pair it") instead of an opaque error.
- **NFC status pills** — a status affordance at the top of the screen surfaces "Reading…" / "Writing…" so you always know what state the tap is in.
- **Create-and-pair** — fill the form, tap a blank tag; the app creates the filament + spool in Spoolman (with `extra.variant` set, and the tag ID saved in the list picked under Spoolman tag storage) and writes the OpenSpool payload to the tag in one motion.
- **Pair another tag** — after the first write, a sheet prompts you to tap a second tag for the same spool. Both UIDs land on the same Spoolman spool, so a printer reading either side of a two-sided spool gets the same answer.
- **Move-on-bind** — if you tap a tag that's already paired with a different spool, the app asks before moving the binding. Confirming sweeps the UID off the source spool(s) and appends it to the target.
- **Side modes** — Raw write (write a payload to a blank tag without binding to Spoolman) and Vendor UID-only pair (bind a vendor / non-NDEF tag's UID to a spool without writing a payload).
- **Pickers + filament metadata** — material / variant / colour / brand pickers with custom-entry support (the "Other" affordance feels like an action, not a checkbox option), plus a "Filament metadata" expander for filament weight, empty spool weight, density, and price. Diameter defaults to 1.75mm at create — no UI surface (edit non-1.75mm filaments via Spoolman web). Variant lives on the main form because it also rides the tag write.
- **Edit a paired spool** — pick a spool from the dropdown, edit weight + metadata, tap Save (and Write to push to the tag if needed). The spool / filament records get PATCHed in Spoolman; the **stale-prefill guard** ensures opening an aged form and saving without edits never overwrites Spoolman's fresher value (printer firmware decrements remaining_weight in the background). Legacy v1 tags whose `subtype` was never written back get promoted into `extra.variant` on the next Write.
- **Per-spool price + empty-spool override** — Spoolman supports both at the spool record level (overriding the filament default per `COALESCE(spool.price, filament.price)` semantics). Editable when creating a new spool; the existing-spool path also unlocks price as a per-spool override (v2.1).
- **Auto-cleanup of orphan records** — if a Save & Write fails partway through (NFC timeout, tag pulled too early, write failure), any spool / filament / vendor records the app created in Spoolman before the failure are best-effort cleaned up so your inventory doesn't accumulate orphans.
- **Settings**
  - Spoolman URL — Save runs a connectivity probe
  - Independent sort orders for the spool dropdown (Material / Brand / ID / Last Used) and the filament picker (Material / Brand / ID), each with Asc/Desc segmented controls
  - Theme toggle (Light / Dark) on the Settings top app bar
  - Currency for the price field — 22-entry dropdown
  - **Spoolman tag storage** (v2.5) — where Spoolman saves your tag IDs: Card UIDs (default) or Spoolman native tags (Spoolman 0.27+). Pick the same as your printer.
  - **Vendor tag support** (collapsed by default) — list of supported brands with a status glyph; per-brand setup tucked behind a small button on the right of the row
- **Spoolman gating** — the Spoolman-dependent form sections hide entirely when no URL is configured, and disable (still visible) when the URL is configured but the server is unreachable. The temperature section stays usable in all states because temps live on the tag, not in Spoolman.
- **Keyboard-aware UI** — snackbar messages slide above the IME keyboard so confirmations and errors aren't hidden mid-edit.
- **In-place v1 → v2 update** — same package id (`com.spoolpainter.app`). v2 installs over v1; no data migration is needed because data lives on tags + Spoolman, not in the app.

## How to install

### From the Play Store

v2 is live on Google Play, on two tracks:

- **[Stable](https://play.google.com/store/apps/details?id=com.spoolpainter.app)** — the production release. Install it like any other app; updates arrive automatically as new releases land.
- **[Open testing (beta)](https://play.google.com/apps/testing/com.spoolpainter.app)** — an opt-in track that gets new features a few days before the stable release. Join it to try new work early and help catch issues before they ship widely.

### Build from source

Requires JDK 17 (`JAVA_HOME` must point to a JDK 17 install). Android Studio Iguana or newer recommended; the Gradle wrapper handles everything else.

```bash
git clone https://github.com/ni4223/SpoolPainter.git
cd SpoolPainter

# Debug build — installs as com.spoolpainter.app.debug, can coexist with v1
./gradlew :app:installDebug
```

For release builds (signed APK / AAB), you also need a local keystore at `~/spoolpainter-release-key.jks` and one of:
- the `KEYSTORE_PASSWORD` env var, or
- `~/spoolpainter-keystore.pwd` containing the password.

```bash
./gradlew :app:assembleRelease   # signed APK
./gradlew :app:bundleRelease     # signed AAB
```

## How to use

1. Install the app and grant the NFC permission on first launch.
2. (Optional but expected for full functionality) Open Settings, paste your Spoolman URL (`http://<host>:7912`), tap Save. The Spoolman-dependent UI unlocks once the connectivity probe succeeds.
3. **To read a tag**: tap any tag with the app open — the UID surfaces in the form. If the tag has an OpenSpool payload, the form prefills.
4. **To pair a new spool**: fill the form, tap a blank tag. The filament + spool are created in Spoolman, the payload is written to the tag, and the sheet asks if you want to pair a second tag with the same spool.
5. **To pair a second tag with an existing spool**: pick the spool from the dropdown and tap a blank tag. Or tap a tag that's already paired with a different spool — the app will ask before moving the binding.

## NFC compatibility

- **Tag types**: NDEF-formattable tags. NTAG215 / NTAG216 give the most headroom; NTAG213 works but is tighter.
- **Vendor / non-NDEF tags**: read-only support since v2.1. Six brands supported (Bambu Lab, Snapmaker, QIDI, Anycubic, Elegoo, Creality). Snapmaker / QIDI / Anycubic / Elegoo work out of the box; Bambu Lab and Creality need a one-time per-brand setup in Settings → Vendor tag support. Decoded tags prefill the form; pairing then runs the standard UID-only "Map tag" flow (no write back to a vendor chip — those chips can't accept one). Decoding only runs on an explicit Read tap, not on passive ambient taps.

## Privacy

- Single-user app. No login, no account.
- No analytics, no telemetry, no crash reporting.
- The Spoolman URL you configure in Settings is the only network destination. The app uses HTTP (cleartext) by default because Spoolman is typically self-hosted on a LAN.
- Tag data is read / written directly between the phone and the NFC tag — nothing else sees it.

## What's coming next (planned)

- **Multi-colour hex.** Support more than one colour per filament (dual / tri-silk spools like Polymaker Panchroma) instead of a single averaged hex.
- Re-pair flow for changing a spool's material / brand after pairing (today material + brand are locked on existing-spool because changing them means "wrong filament picked"; a re-pair flow lets you switch to a different filament cleanly).
- Archive a filament, or unarchive a spool, from the app (today both require the Spoolman web UI).

## Tech stack (developer notes)

- Kotlin (JVM target 11), `compileSdk 36`, `targetSdk 36`, `minSdk 29`
- Jetpack Compose + Material 3, single-Activity Compose-only screens
- Hilt DI + KSP
- Retrofit + Gson + OkHttp logging interceptor (Spoolman API client)
- kotlinx-serialization JSON over DataStore (Settings)
- Native Android NFC API (NDEF; no third-party NFC lib)
- R8 minify + resource shrinking on release; debug builds keep verbose logs

The release build is ~7.6 MB after R8 (8.3 MB AAB); debug is ~70 MB.

## Architecture (developer notes)

Single-Activity Compose-only MVVM with `MainViewModel` orchestrating five use-cases (`ReadAndPairUseCase`, `CreateAndPairUseCase`, `TwoTagUseCase`, `RawWriteUseCase`, `VendorUidOnlyPairUseCase`) plus a `MoveOnBindConfirmer` for cross-spool repair flows. Layers:

- `ui/` — Compose screens + components
- `domain/` — use-cases, primitives (`CardUid`, `TagClassification`, `OpenSpoolPayload`), domain models
- `data/local/` — Settings DataStore, material / brand presets
- `data/remote/spoolman/` — Retrofit + repository
- `hardware/nfc/` — `NfcRepository`, `NfcAdapterWrapper`, intent-arming + tag classification

Component diagram: `aidlc-docs/inception/application-design/application-design-component-diagram.png`.

This repo follows the AIDLC (AI Development Lifecycle) workflow under `aidlc-docs/`. For project-internal context — how the codebase is structured, how features are designed and shipped per unit — start with [`CLAUDE.md`](CLAUDE.md).

## Contributing

Bug reports and testing feedback welcome — open a GitHub issue. PRs against the `main` branch are welcome.

## Support

SpoolPainter is free and open source, with no ads and no paid tiers. If it's
useful and you're buying filament or a printer anyway, ordering through a
referral link below helps support the project:

[![Polymaker](https://img.shields.io/badge/Polymaker-108474?logo=shopify&logoColor=white)](https://shop.polymaker.com/NI42)

[![Snapmaker US](https://img.shields.io/badge/Snapmaker%20US-00B2E3?logo=shopify&logoColor=white)](https://snapmaker-us.myshopify.com?ref=ni42)
[![Snapmaker EU](https://img.shields.io/badge/Snapmaker%20EU-00B2E3?logo=shopify&logoColor=white)](https://snapmaker-eu.myshopify.com?ref=ni42)
[![Snapmaker Global](https://img.shields.io/badge/Snapmaker%20Global-00B2E3?logo=shopify&logoColor=white)](https://test-snapmaker.myshopify.com?ref=ni42)

## License

GPL-3.0 — see [LICENSE](LICENSE) for the full text and [NOTICE](NOTICE)
for third-party attribution.

## Acknowledgements

[Spoolman](https://github.com/Donkie/Spoolman) by Donkie — the inventory backend SpoolPainter syncs with.
