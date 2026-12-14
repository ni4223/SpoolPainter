package com.spoolpainter.app.data.remote.spoolman

import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.domain.primitives.CardUid
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** U29: version gate; S12e: one list in use for lookups and writes, no
 *  card_uids field while native tags are picked, and the version checked only
 *  by Settings and the switch (Reads and Writes trust the picked list). */
@OptIn(ExperimentalCoroutinesApi::class)
class SpoolmanRepositoryNativeTagsTest {

    @get:Rule val tempFolder = TemporaryFolder()

    private val uid = CardUid("04A2B3C4")

    // --- version gate -------------------------------------------------------

    @Test
    fun `version check records old and new servers`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.useServer("0.22.1")
        assertEquals(NativeTagSupport.Unsupported("0.22.1"), h.repository.nativeTagSupport.value)
        h.useServer("0.27.1")
        assertEquals(NativeTagSupport.Supported("0.27.1"), h.repository.nativeTagSupport.value)
    }

    @Test
    fun `refresh doesn't check the version`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.useServer("0.22.1")
        h.fakeApi.info = com.spoolpainter.app.domain.models.SpoolmanInfo(version = "0.27.0")
        h.repository.refresh()
        h.repository.refreshIfStale(force = true)
        assertEquals(NativeTagSupport.Unsupported("0.22.1"), h.repository.nativeTagSupport.value)
        assertTrue(h.fakeApi.callLog.none { it == "getInfo" })
    }

    @Test
    fun `a new URL resets the version and the bound URL`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.useServer("0.27.1")
        h.settingsRepository.setUrl("http://other.local/")
        assertEquals(NativeTagSupport.Unknown, h.repository.nativeTagSupport.value)
        assertEquals("http://other.local/", h.repository.boundUrl.value)
        assertTrue("connecting doesn't check either", h.fakeApi.callLog.none { it == "getInfo" })
    }

    @Test
    fun `a failed version check keeps the last answer`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.useServer("0.27.1")
        h.fakeApi.failGetInfo = FakeSpoolmanApi.Failure.Http(500)
        h.repository.checkServerVersion()
        assertEquals(NativeTagSupport.Supported("0.27.1"), h.repository.nativeTagSupport.value)
    }

    @Test
    fun `old server - pairing writes card_uids only, no native call`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1)
        h.useServer("0.22.1")
        val outcome = h.repository.linkTagToSpool(1, uid)
        assertTrue(outcome is SpoolmanOutcome.Success)
        assertEquals(listOf(uid.hex), h.fakeApi.cardUidsOf(1))
        assertTrue(h.fakeApi.callLog.none { it.startsWith("linkTag") || it.startsWith("unlinkTag") })
    }

    // --- native picked, server older than 0.27 (no fallback) -------------------

    private suspend fun oldServerWithNativePicked(): SpoolmanRepositoryHarness {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.tagSearchIgnoresFilter = true
        h.fakeApi.nativeTagsInPayload = false
        h.fakeApi.failLinkTag = FakeSpoolmanApi.Failure.Http(404, "{\"detail\":\"Not Found\"}")
        h.useServer("0.26.1", trusted = TagStore.Native)
        return h
    }

    @Test
    fun `native picked on an old server - a Read says it needs 0_27, card_uids not used`() = runTest {
        val h = oldServerWithNativePicked()
        h.fakeApi.seedSpool(1, cardUids = listOf(uid.hex))
        h.fakeApi.seedSpool(2)
        val outcome = h.repository.findTagHolders(uid) as SpoolmanOutcome.ParseError
        assertEquals(
            "Spoolman's tag search returned 2 spools for one tag. " +
                "Spoolman native tags need Spoolman 0.27 or newer. Select Card UIDs in Settings.",
            outcome.cause.message,
        )
        assertTrue(h.fakeApi.callLog.none { it.startsWith("listSpools") || it == "getInfo" })
    }

    @Test
    fun `native picked on a one-spool old server - the spool doesn't count as holding the tag`() = runTest {
        val h = oldServerWithNativePicked()
        h.fakeApi.seedSpool(1, cardUids = listOf(uid.hex))
        val holders = (h.repository.findTagHolders(uid) as SpoolmanOutcome.Success).data
        assertTrue(holders.isEmpty())
    }

    @Test
    fun `native picked on an old server - a pair says it needs 0_27 and writes nothing`() = runTest {
        val h = oldServerWithNativePicked()
        h.fakeApi.seedSpool(1)
        h.fakeApi.callLog.clear()
        val outcome = h.repository.linkTagToSpool(1, uid) as SpoolmanOutcome.ParseError
        assertEquals(
            "Spoolman native tags need Spoolman 0.27 or newer. Select Card UIDs in Settings.",
            outcome.cause.message,
        )
        assertTrue(h.fakeApi.cardUidsOf(1).isEmpty())
        assertTrue(h.fakeApi.callLog.none { it.startsWith("patchSpool") || it.startsWith("postField") })
    }

    // --- lookup ----------------------------------------------------------------

    @Test
    fun `card_uids picked - lookup reads the spool list, archived included, native ignored`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(137, cardUids = listOf(uid.hex), archived = true)
        h.fakeApi.seedSpool(44, native = listOf(uid.hex))
        h.fakeApi.seedSpool(9)
        h.useServer("0.27.1", trusted = TagStore.CardUids)
        val holders = (h.repository.findTagHolders(uid) as SpoolmanOutcome.Success).data
        assertEquals(listOf(137), holders.map { it.id })
        assertEquals(listOf("listSpools(limit=1000,offset=0,allowArchived=true)"), h.fakeApi.callLog)
    }

    @Test
    fun `native picked - lookup uses Spoolman's tag search, card_uids ignored`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(137, cardUids = listOf(uid.hex))
        h.fakeApi.seedSpool(44, native = listOf(uid.hex), archived = true)
        h.useServer("0.27.1", trusted = TagStore.Native)
        val holders = (h.repository.findTagHolders(uid) as SpoolmanOutcome.Success).data
        assertEquals(listOf(44), holders.map { it.id })
        assertEquals(listOf("findSpoolsByTag(${uid.hex},allowArchived=true)"), h.fakeApi.callLog)
    }

    // --- writes ----------------------------------------------------------------

    @Test
    fun `0_27 card_uids picked - pairing writes card_uids only, no tag call`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1)
        h.useServer("0.27.1", trusted = TagStore.CardUids)
        assertTrue(h.repository.linkTagToSpool(1, uid) is SpoolmanOutcome.Success)
        assertEquals(listOf(uid.hex), h.fakeApi.cardUidsOf(1))
        assertTrue(h.fakeApi.nativeOf(1).isEmpty())
        assertEquals(listOf("patchSpool"), h.fakeApi.tagWrites.map { it.substringBefore('(') })
    }

    @Test
    fun `0_27 native picked - pairing writes a native tag only, no card_uids PATCH`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1)
        h.useServer("0.27.1", trusted = TagStore.Native)
        assertTrue(h.repository.linkTagToSpool(1, uid) is SpoolmanOutcome.Success)
        assertEquals(listOf(uid.hex), h.fakeApi.nativeOf(1))
        assertTrue(h.fakeApi.cardUidsOf(1).isEmpty())
        assertEquals(listOf("linkTag"), h.fakeApi.tagWrites.map { it.substringBefore('(') })
    }

    @Test
    fun `re-pairing an already linked tag writes nothing`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf(uid.hex), native = listOf(uid.hex))
        for (store in TagStore.entries) {
            h.useServer("0.27.1", trusted = store)
            h.repository.linkTagToSpool(1, uid)
            assertTrue("$store", h.fakeApi.tagWrites.isEmpty())
        }
    }

    @Test
    fun `unlink with a real 204 and no body is a success, card_uids untouched`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf(uid.hex), native = listOf(uid.hex))
        h.useServer("0.27.1", trusted = TagStore.Native)
        val outcome = h.repository.unlinkTagFromSpool(1, uid)
        assertTrue("got $outcome", outcome is SpoolmanOutcome.Success)
        assertTrue(h.fakeApi.nativeOf(1).isEmpty())
        assertEquals(listOf(uid.hex), h.fakeApi.cardUidsOf(1))
    }

    @Test
    fun `unlink answered 404 counts as done`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, native = listOf(uid.hex))
        h.useServer("0.27.1", trusted = TagStore.Native)
        h.fakeApi.failUnlinkTag = FakeSpoolmanApi.Failure.Http(404, "{\"message\":\"Spool 1 has no tag with UID ${uid.hex}.\"}")
        assertTrue(h.repository.unlinkTagFromSpool(1, uid) is SpoolmanOutcome.Success)
    }

    @Test
    fun `a failed native link is the error and card_uids is not tried`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1)
        h.useServer("0.27.1", trusted = TagStore.Native)
        h.fakeApi.failLinkTag = FakeSpoolmanApi.Failure.Http(500, "boom")
        val outcome = h.repository.linkTagToSpool(1, uid)
        assertTrue(outcome is SpoolmanOutcome.HttpError)
        assertTrue(h.fakeApi.callLog.none { it.startsWith("patchSpool") })
        assertTrue(h.fakeApi.cardUidsOf(1).isEmpty())
    }

    @Test
    fun `a tag held by a filament is an error that says so`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1)
        h.fakeApi.filamentTags[uid.hex] = 5
        h.useServer("0.27.1", trusted = TagStore.Native)
        val outcome = h.repository.linkTagToSpool(1, uid) as SpoolmanOutcome.HttpError
        assertEquals(409, outcome.code)
        assertEquals("This tag is linked to filament #5 in Spoolman. Unlink it there first.", outcome.message)
    }

    @Test
    fun `writeTagInStore touches one store only`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1)
        h.useServer("0.27.1")
        h.repository.writeTagInStore(TagStore.Native, 1, uid, add = true)
        assertEquals(listOf(uid.hex), h.fakeApi.nativeOf(1))
        assertTrue(h.fakeApi.cardUidsOf(1).isEmpty())
    }

    @Test
    fun `writeTagInStore refuses native on an old server`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1)
        h.useServer("0.26.1")
        val outcome = h.repository.writeTagInStore(TagStore.Native, 1, uid, add = true)
        assertTrue(outcome is SpoolmanOutcome.ParseError)
        assertNull(h.fakeApi.callLog.firstOrNull { it.startsWith("linkTag") })
    }

    @Test
    fun `a native write refreshes the caches once`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1)
        h.useServer("0.27.1", trusted = TagStore.Native)
        h.repository.linkTagToSpool(1, uid)
        assertEquals(listOf(uid.hex), h.fakeApi.nativeOf(1))
        assertEquals(1, h.fakeApi.callLog.count { it == "listVendors" })
    }

    // --- version unknown: Reads and Writes trust the setting --------------------

    private suspend fun unknownVersion(trusted: TagStore): SpoolmanRepositoryHarness {
        val h = SpoolmanRepositoryHarness(tempFolder, initialUrl = "")
        h.fakeApi.failGetInfo = FakeSpoolmanApi.Failure.Http(500)
        h.settingsRepository.setUrl("http://test.local/")
        h.settingsRepository.setTrustedTagStore(trusted)
        assertEquals(NativeTagSupport.Unknown, h.repository.nativeTagSupport.value)
        return h
    }

    @Test
    fun `unknown version with native picked - a write goes to native, no version check`() = runTest {
        val h = unknownVersion(TagStore.Native)
        h.fakeApi.seedSpool(1)
        h.fakeApi.callLog.clear()
        assertTrue(h.repository.linkTagToSpool(1, uid) is SpoolmanOutcome.Success)
        assertEquals(listOf(uid.hex), h.fakeApi.nativeOf(1))
        assertTrue(h.fakeApi.cardUidsOf(1).isEmpty())
        assertTrue(h.fakeApi.callLog.none { it == "getInfo" })
    }

    @Test
    fun `unknown version with native picked - a lookup uses the tag search, no version check`() = runTest {
        val h = unknownVersion(TagStore.Native)
        h.fakeApi.seedSpool(1, native = listOf(uid.hex))
        h.fakeApi.callLog.clear()
        val holders = (h.repository.findTagHolders(uid) as SpoolmanOutcome.Success).data
        assertEquals(listOf(1), holders.map { it.id })
        assertEquals(listOf("findSpoolsByTag(${uid.hex},allowArchived=true)"), h.fakeApi.callLog)
    }

    @Test
    fun `unknown version with card_uids picked - card_uids only, no version check needed`() = runTest {
        val h = unknownVersion(TagStore.CardUids)
        h.fakeApi.seedSpool(1)
        h.fakeApi.callLog.clear()
        assertTrue(h.repository.linkTagToSpool(1, uid) is SpoolmanOutcome.Success)
        assertEquals(listOf(uid.hex), h.fakeApi.cardUidsOf(1))
        assertTrue(h.fakeApi.callLog.none { it.startsWith("linkTag") || it == "getInfo" })
    }

    // --- the card_uids field (S12e item 4) -----------------------------------------

    @Test
    fun `connect with native picked - no card_uids field, the variant field still made`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder, initialUrl = "")
        h.settingsRepository.setTrustedTagStore(TagStore.Native)
        h.settingsRepository.setUrl("http://test.local/")
        assertTrue(h.fakeApi.callLog.none { it.startsWith("postField(spool") || it == "listFields(spool)" })
        assertTrue(h.fakeApi.callLog.contains("postField(filament,variant)"))
    }

    @Test
    fun `connect with card_uids picked - the card_uids field is made, as before`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder, initialUrl = "")
        h.settingsRepository.setUrl("http://test.local/")
        assertTrue(h.fakeApi.callLog.contains("postField(spool,card_uids)"))
    }

    @Test
    fun `ensureCardUidsField makes only the card_uids field`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        assertTrue(h.repository.ensureCardUidsField() is SpoolmanOutcome.Success)
        assertEquals(listOf("listFields(spool)", "postField(spool,card_uids)"), h.fakeApi.callLog)
    }
}
