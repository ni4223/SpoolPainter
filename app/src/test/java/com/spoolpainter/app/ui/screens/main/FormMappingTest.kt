package com.spoolpainter.app.ui.screens.main

import com.spoolpainter.app.domain.models.OpenSpoolPayload
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.models.SpoolmanVendor
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.ExtraCardUidsCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FormMappingTest {

    private val uid = CardUid("0a1b")

    @Test
    fun `fromSpoolman with known material in default range uses material defaults`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(
                id = 10,
                material = "PLA",
                vendor = SpoolmanVendor(name = "Bambu"),
                color_hex = "ff0000",
                settings_extruder_temp = 200,
                settings_bed_temp = 50,
            ),
        )
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        assertEquals(190, form.tempRanges.extruderMin)
        assertEquals(220, form.tempRanges.extruderMax)
        assertEquals(40, form.tempRanges.bedMin)
        assertEquals(65, form.tempRanges.bedMax)
    }

    @Test
    fun `fromSpoolman with known material out of range uses temp + 20`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(
                id = 10,
                material = "PLA",
                vendor = SpoolmanVendor(name = "Bambu"),
                settings_extruder_temp = 250,
                settings_bed_temp = 90,
            ),
        )
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        assertEquals(250, form.tempRanges.extruderMin)
        assertEquals(270, form.tempRanges.extruderMax)
        assertEquals(90, form.tempRanges.bedMin)
        assertEquals(100, form.tempRanges.bedMax)
    }

    @Test
    fun `fromSpoolman with unknown material synthesises Material from filament temps + density`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(
                id = 10,
                material = "Carbonite",
                settings_extruder_temp = 300,
                settings_bed_temp = 80,
                density = 1.42f,
            ),
        )
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        // Custom material name (not in preset list) is preserved so the
        // picker displays it instead of falling back to blank.
        assertNotNull(form.material)
        assertEquals("Carbonite", form.material?.name)
        assertEquals(1.42f, form.material?.density)
        assertEquals(300, form.tempRanges.extruderMin)
        assertEquals(320, form.tempRanges.extruderMax)
        assertEquals(80, form.tempRanges.bedMin)
        assertEquals(90, form.tempRanges.bedMax)
    }

    @Test
    fun `fromSpoolman normalises color_hex`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 10, material = "PLA", color_hex = "#aabbcc"),
        )
        assertEquals("AABBCC", FormMapping.fromSpoolman(spool, uid, rawWriteMode = false).colorHex)
    }

    // U33 / UI-75: Spoolman stores alpha at the end; the form shows the RGB.
    @Test
    fun `fromSpoolman reads a transparent RRGGBBAA colour as its RGB`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 10, material = "PLA", color_hex = "FF000080"),
        )
        assertEquals("FF0000", FormMapping.fromSpoolman(spool, uid, rawWriteMode = false).colorHex)
    }

    @Test
    fun `fromFilament reads a transparent RRGGBBAA colour as its RGB`() {
        val filament = SpoolmanFilament(id = 10, material = "PLA", color_hex = "FFFFFF80")
        assertEquals("FFFFFF", FormMapping.fromFilament(filament, rawWriteMode = false).colorHex)
    }

    @Test
    fun `fromOpenSpool reads an 8-character tag colour as its RGB`() {
        val payload = OpenSpoolPayload(
            type = "PLA",
            colorHex = "ff000080",
            brand = "Bambu",
            minTemp = "200",
            maxTemp = "215",
        )
        assertEquals("FF0000", FormMapping.fromOpenSpool(uid, payload, rawWriteMode = false).colorHex)
    }

    // U32 B1 (D1, #12): no Extruder/Bed Temp on the filament → preset temps,
    // so the spool can be saved. PLA preset: nozzle 190-220, bed 40-65.
    @Test
    fun `fromSpoolman with null temps falls back to the material preset`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 10, material = "PLA", color_hex = "FF0000",
                vendor = SpoolmanVendor(id = 1, name = "Polymaker")),
        )
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        assertEquals(190, form.tempRanges.extruderMin)
        assertEquals(220, form.tempRanges.extruderMax)
        assertEquals(40, form.tempRanges.bedMin)
        assertEquals(65, form.tempRanges.bedMax)
        assertNull(form.saveBlocker)
    }

    @Test
    fun `fromFilament with null temps fills min and max from the preset`() {
        val filament = SpoolmanFilament(id = 10, material = "PLA", color_hex = "FF0000")
        val form = FormMapping.fromFilament(filament, rawWriteMode = false)
        assertEquals(190, form.tempRanges.extruderMin)
        assertEquals(220, form.tempRanges.extruderMax)
        assertEquals(40, form.tempRanges.bedMin)
        assertEquals(65, form.tempRanges.bedMax)
    }

    @Test
    fun `fromFilament with an Extruder Temp keeps it as min`() {
        val filament = SpoolmanFilament(id = 10, material = "PLA", settings_extruder_temp = 205, settings_bed_temp = 55)
        val form = FormMapping.fromFilament(filament, rawWriteMode = false)
        assertEquals(205, form.tempRanges.extruderMin)
        assertEquals(220, form.tempRanges.extruderMax)
        assertEquals(55, form.tempRanges.bedMin)
    }

    // U32 FN1: PLA preset max is 220/65; a hotter filament gave min > max and
    // blocked Save. Max now follows the existing-spool rule (+20 / +10).
    @Test
    fun `fromFilament with a temp above the preset max keeps max above min`() {
        val filament = SpoolmanFilament(
            id = 10, material = "PLA", color_hex = "FF0000",
            vendor = SpoolmanVendor(id = 1, name = "Polymaker"),
            settings_extruder_temp = 230, settings_bed_temp = 70,
        )
        val form = FormMapping.fromFilament(filament, rawWriteMode = false)
        assertEquals(230, form.tempRanges.extruderMin)
        assertEquals(250, form.tempRanges.extruderMax)
        assertEquals(70, form.tempRanges.bedMin)
        assertEquals(80, form.tempRanges.bedMax)
        assertNull(form.saveBlocker)
    }

    // U32 FN3: PLA at 200 shows the preset 190-220; an untouched Save must
    // not rewrite the filament's 200 with 190.
    @Test
    fun `untouched in-range temps are not sent to the filament`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 10, material = "PLA", settings_extruder_temp = 200, settings_bed_temp = 50),
        )
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        assertEquals(190, form.tempRanges.extruderMin)
        val overrides = form.toExpanderOverrides()
        assertNull(overrides.extruderTemp)
        assertNull(overrides.bedTemp)
    }

    @Test
    fun `edited temps are sent to the filament`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 10, material = "PLA", settings_extruder_temp = 200, settings_bed_temp = 50),
        )
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        val edited = form.copy(tempRanges = form.tempRanges.copy(extruderMin = 205, bedMin = 60))
        assertEquals(205, edited.toExpanderOverrides().extruderTemp)
        assertEquals(60, edited.toExpanderOverrides().bedTemp)
    }

    @Test
    fun `fromSpoolman carries used weight for the initial weight basis`() {
        val spool = SpoolmanSpool(id = 1, filament = SpoolmanFilament(id = 10, material = "PLA"), used_weight = 300f)
        assertEquals(300f, FormMapping.fromSpoolman(spool, uid, rawWriteMode = false).usedWeightG)
    }

    // U32 B2 (D2), U38: empty-spool weight falls back spool → filament → vendor.
    @Test
    fun `fromSpoolman empty spool weight falls back to the vendor`() {
        val vendor = SpoolmanVendor(id = 1, name = "Polymaker", empty_spool_weight = 180f)
        val spool = SpoolmanSpool(id = 1, filament = SpoolmanFilament(id = 10, material = "PLA", vendor = vendor))
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        assertEquals(180f, form.emptySpoolWeightG)
        assertEquals(180f, form.prefilledEmptySpoolWeightG)
    }

    @Test
    fun `fromSpoolman empty spool weight prefers spool then filament over vendor`() {
        val vendor = SpoolmanVendor(id = 1, name = "Polymaker", empty_spool_weight = 180f)
        val f = SpoolmanFilament(id = 10, material = "PLA", vendor = vendor)
        assertEquals(
            160f,
            FormMapping.fromSpoolman(SpoolmanSpool(id = 1, filament = f.copy(spool_weight = 150f), spool_weight = 160f), uid, false)
                .emptySpoolWeightG,
        )
        assertEquals(
            150f,
            FormMapping.fromSpoolman(SpoolmanSpool(id = 1, filament = f.copy(spool_weight = 150f)), uid, false).emptySpoolWeightG,
        )
    }

    // U32 B3: the spool's initial weight is carried so Save can raise it.
    @Test
    fun `fromSpoolman carries the spool initial weight`() {
        val spool = SpoolmanSpool(id = 1, filament = SpoolmanFilament(id = 10, material = "PLA"), initial_weight = 1000f)
        assertEquals(1000f, FormMapping.fromSpoolman(spool, uid, rawWriteMode = false).initialWeightG)
    }

    @Test
    fun `fromSpoolman prefills remaining_weight and keeps the Measured default`() {
        // Picker stays in Measured by default (user preference). Editing works
        // in Measured because the field displays measuredEntry directly and the
        // handler clamps the derived remaining ≥ 0 instead of swallowing input.
        val spool = SpoolmanSpool(
            id = 1,
            remaining_weight = 730f,
            filament = SpoolmanFilament(id = 10, material = "PLA"),
        )
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        assertEquals(WeightMethod.Measured, form.weightMethod)
        assertEquals(730f, form.remainingWeightG)
    }

    @Test
    fun `fromSpoolman empty-spool weight prefers per-spool override over filament default`() {
        // U38 (issue #25): reverses UI-40, which matched a Spoolman edit-page
        // bug fixed in 0.23.0.
        val spool = SpoolmanSpool(
            id = 71,
            remaining_weight = 823.56f,
            spool_weight = 172f,
            filament = SpoolmanFilament(id = 64, material = "PLA", spool_weight = 193f),
        )
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        assertEquals(172f, form.emptySpoolWeightG)
        assertEquals(172f, form.prefilledEmptySpoolWeightG)
    }

    // U39
    @Test
    fun `fromSpoolman loads the location trimmed, blank as none`() {
        fun map(l: String?) = FormMapping.fromSpoolman(
            SpoolmanSpool(id = 1, location = l, filament = SpoolmanFilament(id = 10, material = "PLA")), uid, false,
        )
        assertEquals("Shelf A", map(" Shelf A ").location)
        assertEquals("Shelf A", map(" Shelf A ").prefilledLocation)
        assertNull(map("  ").location)
        assertNull(map(null).location)
    }

    @Test
    fun `fromSpoolman keeps a per-spool empty weight of zero`() {
        // A refill with no spool: 0 is a real value, not "unset".
        val spool = SpoolmanSpool(
            id = 1,
            spool_weight = 0f,
            filament = SpoolmanFilament(id = 10, material = "PLA", spool_weight = 193f),
        )
        assertEquals(0f, FormMapping.fromSpoolman(spool, uid, rawWriteMode = false).emptySpoolWeightG)
    }

    @Test
    fun `fromSpoolman empty-spool weight falls back to per-spool when filament has none`() {
        val spool = SpoolmanSpool(
            id = 71,
            spool_weight = 172f,
            filament = SpoolmanFilament(id = 64, material = "PLA"),
        )
        val form = FormMapping.fromSpoolman(spool, uid, rawWriteMode = false)
        assertEquals(172f, form.emptySpoolWeightG)
    }

    @Test
    fun `fromOpenSpool parses int temps`() {
        val payload = OpenSpoolPayload(
            type = "PLA",
            colorHex = "00FF00",
            brand = "Bambu",
            minTemp = "200",
            maxTemp = "215",
            bedMinTemp = "55",
            bedMaxTemp = "70",
        )
        val form = FormMapping.fromOpenSpool(uid, payload, rawWriteMode = false)
        assertEquals(200, form.tempRanges.extruderMin)
        assertEquals(215, form.tempRanges.extruderMax)
        assertEquals(55, form.tempRanges.bedMin)
        assertEquals(70, form.tempRanges.bedMax)
    }

    @Test
    fun `fromOpenSpool unparseable temps fall back to material defaults`() {
        val payload = OpenSpoolPayload(
            type = "PLA",
            colorHex = "00FF00",
            brand = "Bambu",
            minTemp = "lo",
            maxTemp = "hi",
        )
        val form = FormMapping.fromOpenSpool(uid, payload, rawWriteMode = false)
        assertEquals(190, form.tempRanges.extruderMin)
        assertEquals(220, form.tempRanges.extruderMax)
    }

    @Test
    fun `fromOpenSpool subtype Basic yields null variant`() {
        val payload = OpenSpoolPayload(
            type = "PLA",
            colorHex = null,
            brand = "Bambu",
            minTemp = "200",
            maxTemp = "215",
            subtype = "Basic",
        )
        assertNull(FormMapping.fromOpenSpool(uid, payload, rawWriteMode = false).variant)
    }

    @Test
    fun `fromOpenSpool subtype Matte yields variant`() {
        val payload = OpenSpoolPayload(
            type = "PLA",
            colorHex = null,
            brand = "Bambu",
            minTemp = "200",
            maxTemp = "215",
            subtype = "Matte",
        )
        assertEquals("Matte", FormMapping.fromOpenSpool(uid, payload, rawWriteMode = false).variant)
    }

    @Test
    fun `fromOpenSpool normalises color_hex`() {
        val payload = OpenSpoolPayload(
            type = "PLA",
            colorHex = "#aabbcc",
            brand = "Bambu",
            minTemp = "200",
            maxTemp = "215",
        )
        assertEquals("AABBCC", FormMapping.fromOpenSpool(uid, payload, rawWriteMode = false).colorHex)
    }

    @Test
    fun `fromOpenSpool with unknown type synthesises transient material`() {
        val payload = OpenSpoolPayload(
            type = "Carbonite",
            colorHex = null,
            brand = "Imperial",
            minTemp = "350",
            maxTemp = "380",
            bedMinTemp = "120",
            bedMaxTemp = "140",
        )
        val form = FormMapping.fromOpenSpool(uid, payload, rawWriteMode = false)
        assertNotNull(form.material)
        assertEquals("Carbonite", form.material?.name)
        assertEquals(350, form.tempRanges.extruderMin)
    }

    @Test
    fun `blankForm resets to defaults and preserves cardUid and rawWriteMode`() {
        val form = FormMapping.blankForm(uid, rawWriteMode = true)
        assertEquals(uid, form.cardUid)
        // Form defaults (UI-27): PLA material, no brand, White colour, no variant.
        // Brand defaults to null so canSubmit gates Save & Write until the
        // user explicitly picks/types a brand.
        assertEquals("PLA", form.material?.name)
        assertNull(form.brand)
        assertEquals("FFFFFF", form.colorHex)
        assertNull(form.variant)
        assertEquals(true, form.rawWriteMode)
    }

    @Test
    fun `fromSpoolman with card_uids decodes UID into form`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 10, material = "PLA"),
            extra = mapOf(
                "card_uids" to ExtraCardUidsCodec.encode(listOf(CardUid("AABBCCDD"))),
            ),
        )
        val form = FormMapping.fromSpoolman(
            spool = spool,
            currentUid = null,
            rawWriteMode = false,
            uidSource = FormMapping.SpoolmanUidSource.FromSpoolTagsOrClear,
        )
        assertEquals(CardUid("AABBCCDD"), form.cardUid)
    }

    @Test
    fun `fromSpoolman without card_uids clears UID`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 10, material = "PLA"),
            extra = null,
        )
        val form = FormMapping.fromSpoolman(
            spool = spool,
            currentUid = uid,
            rawWriteMode = false,
            uidSource = FormMapping.SpoolmanUidSource.FromSpoolTagsOrClear,
        )
        assertNull(form.cardUid)
    }

    @Test
    fun `fromSpoolman with multiUid in card_uids picks first UID`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 10, material = "PLA"),
            extra = mapOf(
                "card_uids" to ExtraCardUidsCodec.encode(
                    listOf(CardUid("AABBCCDD"), CardUid("11223344"), CardUid("DEADBEEF")),
                ),
            ),
        )
        val form = FormMapping.fromSpoolman(
            spool = spool,
            currentUid = null,
            rawWriteMode = false,
            uidSource = FormMapping.SpoolmanUidSource.FromSpoolTagsOrClear,
        )
        assertEquals(CardUid("AABBCCDD"), form.cardUid)
    }

    @Test
    fun `fromSpoolman on native takes the UID from native tags, not card_uids`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 10, material = "PLA"),
            extra = mapOf("card_uids" to ExtraCardUidsCodec.encode(listOf(CardUid("AABBCCDD")))),
            tags = listOf(com.spoolpainter.app.domain.models.SpoolmanTag(uid = "11:22:33:44")),
        )
        val form = FormMapping.fromSpoolman(
            spool = spool,
            currentUid = null,
            rawWriteMode = false,
            uidSource = FormMapping.SpoolmanUidSource.FromSpoolTagsOrClear,
            tagStore = com.spoolpainter.app.data.local.TagStore.Native,
        )
        assertEquals(CardUid("11223344"), form.cardUid)
    }
}
