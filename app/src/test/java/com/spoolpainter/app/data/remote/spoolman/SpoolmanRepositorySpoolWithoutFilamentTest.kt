package com.spoolpainter.app.data.remote.spoolman

import com.google.gson.Gson
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.models.hasFilament
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.ExtraCardUidsCodec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * UI-78 / U36: a spool the server sends without a filament is skipped, so no
 * screen ever reads `spool.filament` as null (Play crash on 2.4.1).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SpoolmanRepositorySpoolWithoutFilamentTest {

    @get:Rule val tempFolder = TemporaryFolder()

    private val gson = Gson()

    private fun good(id: Int, extra: Map<String, String>? = null) = SpoolmanSpool(
        id = id,
        filament = SpoolmanFilament(id = 100 + id, material = "PLA"),
        extra = extra,
    )

    /** Built by Gson from JSON, the way a server reply arrives. */
    private fun noFilament(json: String): SpoolmanSpool =
        gson.fromJson(json, SpoolmanSpool::class.java)

    private fun cardUids(hex: String) = mapOf("card_uids" to ExtraCardUidsCodec.encode(listOf(CardUid(hex))))

    @Test
    fun `Gson leaves filament null when the key is missing or null`() {
        assertFalse(noFilament("""{"id":2}""").hasFilament())
        assertFalse(noFilament("""{"id":2,"filament":null}""").hasFilament())
        assertTrue(good(1).hasFilament())
    }

    @Test
    fun `refresh skips a spool without a filament and keeps the rest`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.spoolList += good(1)
        h.fakeApi.spoolList += noFilament("""{"id":2,"archived":false}""")
        h.fakeApi.spoolList += noFilament("""{"id":3,"filament":null}""")
        h.fakeApi.spoolList += good(4)

        val outcome = h.repository.refresh()

        assertEquals(SpoolmanOutcome.Success(Unit), outcome)
        assertEquals(listOf(1, 4), h.repository.spools.value.map { it.id })
        assertTrue(h.repository.spools.value.all { it.filament.material == "PLA" })
    }

    @Test
    fun `fetchAllSpools skips a spool without a filament`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.spoolList += noFilament("""{"id":2}""")
        h.fakeApi.spoolList += good(1)

        val outcome = h.repository.fetchAllSpools()

        assertEquals(listOf(1), (outcome as SpoolmanOutcome.Success).data.map { it.id })
    }

    @Test
    fun `Card UIDs lookup skips a matching spool without a filament`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.spoolList += noFilament(
            """{"id":2,"extra":{"card_uids":${gson.toJson(ExtraCardUidsCodec.encode(listOf(CardUid("AABBCCDD"))))}}}""",
        )
        h.fakeApi.spoolList += good(1, extra = cardUids("AABBCCDD"))

        val outcome = h.repository.findTagHolders(CardUid("AABBCCDD"))

        assertEquals(listOf(1), (outcome as SpoolmanOutcome.Success).data.map { it.id })
    }

    @Test
    fun `getSpool without a filament is a parse error, not a spool`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.spoolList += noFilament("""{"id":2}""")

        val outcome = h.repository.getSpool(2)

        assertTrue(outcome is SpoolmanOutcome.ParseError)
        val message = (outcome as SpoolmanOutcome.ParseError).cause.message.orEmpty()
        assertTrue(message, message.contains("#2") && message.contains("without a filament"))
    }

    @Test
    fun `good replies are unchanged`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.spoolList += good(1)
        h.fakeApi.spoolList += good(2)

        assertEquals(1, (h.repository.getSpool(1) as SpoolmanOutcome.Success).data.id)
        assertEquals(
            listOf(1, 2),
            (h.repository.fetchAllSpools() as SpoolmanOutcome.Success).data.map { it.id },
        )
    }
}
