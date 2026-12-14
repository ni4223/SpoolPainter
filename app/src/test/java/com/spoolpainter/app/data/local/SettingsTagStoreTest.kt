package com.spoolpainter.app.data.local

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** U29 S1: the trusted tag store setting survives old payloads and round-trips. */
class SettingsTagStoreTest {

    @Test
    fun `a pre-U29 payload reads back as card_uids`() = runTest {
        val legacy = """{"url":"http://nas:7912","lastSeenWhatsNewVersion":119}"""
        val read = SettingsSerializer.readFrom(ByteArrayInputStream(legacy.toByteArray()))
        assertEquals(TagStore.CardUids, read.trustedTagStore)
        assertEquals("http://nas:7912", read.url)
    }

    @Test
    fun `native round-trips`() = runTest {
        val out = ByteArrayOutputStream()
        SettingsSerializer.writeTo(Settings(trustedTagStore = TagStore.Native), out)
        val read = SettingsSerializer.readFrom(ByteArrayInputStream(out.toByteArray()))
        assertEquals(TagStore.Native, read.trustedTagStore)
    }

    @Test
    fun `an unknown store value falls back to card_uids`() = runTest {
        val odd = """{"trustedTagStore":"Both"}"""
        val read = SettingsSerializer.readFrom(ByteArrayInputStream(odd.toByteArray()))
        assertEquals(TagStore.CardUids, read.trustedTagStore)
    }
}
