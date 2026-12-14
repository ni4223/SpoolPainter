package com.spoolpainter.app.ui.screens.settings

import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.remote.spoolman.NativeTagSupport
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.usecases.SwitchTagStoreUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagStoreSwitchTextTest {

    @Test
    fun `old server - caption says why native is greyed out, and to select Card UIDs if picked`() {
        assertEquals(
            "Spoolman native tags need Spoolman 0.27 or newer. You're on 0.22.1.",
            TagStoreSwitchText.caption(NativeTagSupport.Unsupported("0.22.1"), TagStore.CardUids, urlSet = true),
        )
        assertEquals(
            "Spoolman native tags need Spoolman 0.27 or newer. You're on 0.22.1. Select Card UIDs.",
            TagStoreSwitchText.caption(NativeTagSupport.Unsupported("0.22.1"), TagStore.Native, urlSet = true),
        )
        assertEquals(
            "Spoolman native tags need Spoolman 0.27 or newer.",
            TagStoreSwitchText.caption(NativeTagSupport.Unknown, TagStore.CardUids, urlSet = false),
        )
    }

    @Test
    fun `caption - version not known yet, and 0_27 or newer`() {
        assertEquals(
            "Couldn't check your Spoolman version yet.",
            TagStoreSwitchText.caption(NativeTagSupport.Unknown, TagStore.CardUids, urlSet = true),
        )
        assertEquals(
            "Couldn't check your Spoolman version yet.",
            TagStoreSwitchText.caption(NativeTagSupport.Unknown, TagStore.Native, urlSet = true),
        )
        assertEquals(
            "Where Spoolman saves your tag UIDs. Pick the same as your printer.",
            TagStoreSwitchText.caption(NativeTagSupport.Supported("0.27.1"), TagStore.CardUids, urlSet = true),
        )
    }

    @Test
    fun `info line - option B, no version`() {
        assertEquals(
            "SpoolPainter now supports Spoolman native tags. Update Spoolman to 0.27 or newer to try it.",
            TagStoreSwitchText.INFO_LINE,
        )
    }

    @Test
    fun `option labels are the printer's own names`() {
        assertEquals("Card UIDs", TagStoreSwitchText.optionLabel(TagStore.CardUids))
        assertEquals("Spoolman native tags", TagStoreSwitchText.optionLabel(TagStore.Native))
    }

    @Test
    fun `confirm counts changes and skips and says app first`() {
        val plan = SwitchTagStoreUseCase.Plan(
            TagStore.Native,
            changes = listOf(SwitchTagStoreUseCase.Change(CardUid("AA"), 1, emptyList())),
            skipped = listOf(SwitchTagStoreUseCase.Skipped(CardUid("DD"), listOf(5, 6))),
        )
        assertEquals(
            "1 tag will be added or moved in Spoolman native tags to match Card UIDs.\n\n" +
                "1 tag on more than one spool will be skipped (listed after).\n\n" +
                "Only switch if your printer uses Spoolman native tags too. Otherwise it won't find tags you pair from now on.\n\n" +
                "Switch the app first, then the printer (firmware-config → Spoolman Tag Storage).",
            TagStoreSwitchText.confirmBody(plan),
        )
    }

    @Test
    fun `confirm back to Card UIDs has no printer warning`() {
        val plan = SwitchTagStoreUseCase.Plan(TagStore.CardUids, changes = emptyList(), skipped = emptyList())
        assertEquals(
            "Nothing to change: Card UIDs already match Spoolman native tags.\n\n" +
                "Switch the app first, then the printer (firmware-config → Spoolman Tag Storage).",
            TagStoreSwitchText.confirmBody(plan),
        )
    }

    @Test
    fun `done uses the printer's own option name and lists skips`() {
        val plan = SwitchTagStoreUseCase.Plan(
            TagStore.Native,
            changes = emptyList(),
            skipped = listOf(SwitchTagStoreUseCase.Skipped(CardUid("DD"), listOf(5, 6))),
        )
        val body = TagStoreSwitchText.doneBody(SwitchTagStoreUseCase.Result.Switched(plan))
        assertTrue(body, body.contains("firmware-config → Spoolman Tag Storage → Spoolman native tags."))
        assertTrue(body, body.contains("• DD on #5, #6"))
    }
}
