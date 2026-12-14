package com.spoolpainter.app.domain.primitives

import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.models.SpoolmanTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpoolTagUidsTest {

    @Test
    fun `normalise matches Spoolman's rule`() {
        assertEquals(CardUid("04A2B3C4"), SpoolTagUids.normalise("04:a2-b3 c4"))
        assertEquals(CardUid("04A2B3C4"), SpoolTagUids.normalise("0x04a2b3c4"))
        assertNull(SpoolTagUids.normalise("not-hex"))
        assertNull(SpoolTagUids.normalise(null))
        assertNull(SpoolTagUids.normalise(""))
    }

    @Test
    fun `inStore reads one list only`() {
        val spool = SpoolmanSpool(
            id = 1,
            filament = SpoolmanFilament(id = 1),
            extra = mapOf("card_uids" to ExtraCardUidsCodec.encode(listOf(CardUid("AA"), CardUid("BB")))),
            tags = listOf(SpoolmanTag(uid = "BB"), SpoolmanTag(uid = "CC"), SpoolmanTag(uid = null)),
        )
        assertEquals(listOf(CardUid("AA"), CardUid("BB")), SpoolTagUids.inStore(TagStore.CardUids, spool))
        assertEquals(listOf(CardUid("BB"), CardUid("CC")), SpoolTagUids.inStore(TagStore.Native, spool))
    }

    @Test
    fun `a spool from an old server has no native tags`() {
        val spool = SpoolmanSpool(id = 1, filament = SpoolmanFilament(id = 1), tags = null)
        assertEquals(emptyList<CardUid>(), SpoolTagUids.native(spool))
    }
}
