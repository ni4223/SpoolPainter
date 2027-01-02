package com.spoolpainter.app.domain.usecases

import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.remote.spoolman.FakeSpoolmanApi
import com.spoolpainter.app.data.remote.spoolman.SpoolmanOutcome
import com.spoolpainter.app.data.remote.spoolman.SpoolmanRepositoryHarness
import com.spoolpainter.app.data.remote.spoolman.cardUidsOf
import com.spoolpainter.app.data.remote.spoolman.nativeOf
import com.spoolpainter.app.data.remote.spoolman.seedSpool
import com.spoolpainter.app.data.remote.spoolman.tagWrites
import com.spoolpainter.app.data.remote.spoolman.useServer
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.NfcResult
import com.spoolpainter.app.domain.primitives.TagClassification
import com.spoolpainter.app.support.FakeMoveOnBindConfirmer
import com.spoolpainter.app.support.FakeNfcRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** U29 S12e against the real repository and a fake 0.27 server: Read and
 *  move-on-bind use the one list in use; the switch copies into the new list
 *  (D7). */
@OptIn(ExperimentalCoroutinesApi::class)
class TagStoresUseCasesTest {

    @get:Rule val tempFolder = TemporaryFolder()

    private val uid = CardUid("04A2B3C4")
    private val confirmer = FakeMoveOnBindConfirmer()

    private fun moveOnBind(h: SpoolmanRepositoryHarness) = MoveOnBindUseCaseImpl(h.repository, confirmer)
    private fun switch(h: SpoolmanRepositoryHarness) = SwitchTagStoreUseCase(h.repository, h.settingsRepository)

    private suspend fun read(h: SpoolmanRepositoryHarness): ReadAndPairResult {
        val nfc = FakeNfcRepository()
        nfc.setBufferedTap(NfcResult.Success(uid, TagClassification.Blank))
        return ReadAndPairUseCase(nfc, h.repository).invoke()
    }

    // --- Read (S12e item 1, S8) ---------------------------------------------------

    @Test
    fun `read on card_uids searches card_uids only and writes nothing`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(137, cardUids = listOf(uid.hex))
        h.fakeApi.seedSpool(44, native = listOf(uid.hex))
        h.useServer("0.27.1", trusted = TagStore.CardUids)
        val result = read(h) as ReadAndPairResult.Success.PrefillFromSpoolman
        assertEquals(137, result.spool.id)
        assertEquals(listOf("listSpools(limit=1000,offset=0,allowArchived=true)"), h.fakeApi.callLog)
    }

    @Test
    fun `read on native uses Spoolman's tag search only and writes nothing`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(137, cardUids = listOf(uid.hex))
        h.fakeApi.seedSpool(44, native = listOf(uid.hex))
        h.useServer("0.27.1", trusted = TagStore.Native)
        val result = read(h) as ReadAndPairResult.Success.PrefillFromSpoolman
        assertEquals(44, result.spool.id)
        assertEquals(listOf("findSpoolsByTag(${uid.hex},allowArchived=true)"), h.fakeApi.callLog)
    }

    @Test
    fun `card_uids picked, tag only in native - finds nothing`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(137, native = listOf(uid.hex))
        h.useServer("0.27.1", trusted = TagStore.CardUids)
        assertTrue(read(h) is ReadAndPairResult.Success.BlankForm)
        assertTrue(h.fakeApi.callLog.none { it.startsWith("findSpoolsByTag") })
        assertTrue(h.fakeApi.tagWrites.isEmpty())
    }

    @Test
    fun `native picked, tag only in card_uids - finds nothing`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(45, cardUids = listOf(uid.hex))
        h.useServer("0.27.1", trusted = TagStore.Native)
        assertTrue(read(h) is ReadAndPairResult.Success.BlankForm)
        assertTrue(h.fakeApi.callLog.none { it.startsWith("listSpools") })
        assertTrue(h.fakeApi.tagWrites.isEmpty())
    }

    @Test
    fun `read with several spools in card_uids shows the picker`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf(uid.hex))
        h.fakeApi.seedSpool(2, cardUids = listOf(uid.hex))
        h.useServer("0.27.1", trusted = TagStore.CardUids)
        val result = read(h) as ReadAndPairResult.Ambiguous
        assertEquals(listOf(1, 2), result.matches.map { it.id })
        assertTrue(h.fakeApi.tagWrites.isEmpty())
    }

    @Test
    fun `a tag search that returns several spools is an error, not a picker`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, native = listOf(uid.hex))
        h.fakeApi.seedSpool(2)
        h.useServer("0.27.1", trusted = TagStore.Native)
        h.fakeApi.tagSearchIgnoresFilter = true
        assertTrue(read(h) is ReadAndPairResult.SpoolmanFailed)
    }

    @Test
    fun `read on an old server is as before`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(137, cardUids = listOf(uid.hex))
        h.useServer("0.22.1")
        val result = read(h) as ReadAndPairResult.Success.PrefillFromSpoolman
        assertEquals(137, result.spool.id)
        assertTrue(h.fakeApi.callLog.none { it.startsWith("findSpoolsByTag") })
    }

    @Test
    fun `native picked on an old server - the read fails, card_uids not used`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(137, cardUids = listOf(uid.hex))
        h.fakeApi.seedSpool(138)
        h.fakeApi.tagSearchIgnoresFilter = true
        h.fakeApi.nativeTagsInPayload = false
        h.useServer("0.26.1", trusted = TagStore.Native)
        assertTrue(read(h) is ReadAndPairResult.SpoolmanFailed)
        assertTrue(h.fakeApi.callLog.none { it.startsWith("listSpools") })
    }

    // --- move-on-bind (S12e item 2) -----------------------------------------------

    @Test
    fun `on card_uids, a pair moves the tag in card_uids only`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf(uid.hex), native = listOf(uid.hex))
        h.fakeApi.seedSpool(2)
        h.useServer("0.27.1", trusted = TagStore.CardUids)
        val outcome = moveOnBind(h).invoke(uid, 2)
        assertEquals(MoveOnBindUseCase.Outcome.Moved(listOf(1)), outcome)
        assertTrue(h.fakeApi.cardUidsOf(1).isEmpty())
        assertEquals(listOf(uid.hex), h.fakeApi.cardUidsOf(2))
        assertEquals("native untouched", listOf(uid.hex), h.fakeApi.nativeOf(1))
        assertTrue(h.fakeApi.callLog.none { it.startsWith("linkTag") || it.startsWith("unlinkTag") })
    }

    @Test
    fun `on native, a pair moves the tag in native only`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf(uid.hex), native = listOf(uid.hex))
        h.fakeApi.seedSpool(2)
        h.useServer("0.27.1", trusted = TagStore.Native)
        val outcome = moveOnBind(h).invoke(uid, 2)
        assertEquals(MoveOnBindUseCase.Outcome.Moved(listOf(1)), outcome)
        assertTrue(h.fakeApi.nativeOf(1).isEmpty())
        assertEquals(listOf(uid.hex), h.fakeApi.nativeOf(2))
        assertEquals("card_uids untouched", listOf(uid.hex), h.fakeApi.cardUidsOf(1))
        assertTrue(h.fakeApi.callLog.none { it.startsWith("patchSpool") })
    }

    // U40 D7: the Archive box says the tag can still be moved.
    @Test
    fun `on card_uids, a tag on an archived spool is asked about and moved`() =
        archivedHolderIsMoved(TagStore.CardUids)

    @Test
    fun `on native, a tag on an archived spool is asked about and moved`() =
        archivedHolderIsMoved(TagStore.Native)

    private fun archivedHolderIsMoved(store: TagStore) = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf(uid.hex), native = listOf(uid.hex), archived = true)
        h.fakeApi.seedSpool(2)
        h.useServer("0.27.1", trusted = store)
        assertEquals(MoveOnBindUseCase.Outcome.Moved(listOf(1)), moveOnBind(h).invoke(uid, 2))
        assertEquals(1, confirmer.confirmCalls)
    }

    @Test
    fun `on card_uids, a tag only in native elsewhere is not asked about`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, native = listOf(uid.hex))
        h.fakeApi.seedSpool(2)
        h.useServer("0.27.1", trusted = TagStore.CardUids)
        assertEquals(MoveOnBindUseCase.Outcome.Proceed, moveOnBind(h).invoke(uid, 2))
        assertEquals(0, confirmer.confirmCalls)
        assertTrue(h.fakeApi.tagWrites.isEmpty())
    }

    // --- store switch line-up (D7) ----------------------------------------------

    @Test
    fun `switch to native adds missing links, moves stale ones, skips duplicates`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf("AA"))                       // add
        h.fakeApi.seedSpool(2, cardUids = listOf("BB"))                       // move off 3
        h.fakeApi.seedSpool(3, native = listOf("BB"))
        h.fakeApi.seedSpool(4, cardUids = listOf("CC"), native = listOf("CC")) // already
        h.fakeApi.seedSpool(5, cardUids = listOf("DD"))                       // duplicate
        h.fakeApi.seedSpool(6, cardUids = listOf("DD"))
        h.fakeApi.seedSpool(7, cardUids = listOf("EE"), archived = true)      // archived: add
        h.fakeApi.seedSpool(8, native = listOf("FF"))                         // native only: kept
        h.useServer("0.27.1", trusted = TagStore.CardUids)

        val plan = (switch(h).plan(TagStore.Native) as SpoolmanOutcome.Success).data
        assertEquals(
            listOf(
                SwitchTagStoreUseCase.Change(CardUid("AA"), 1, emptyList()),
                SwitchTagStoreUseCase.Change(CardUid("BB"), 2, listOf(3)),
                SwitchTagStoreUseCase.Change(CardUid("EE"), 7, emptyList()),
            ),
            plan.changes,
        )
        assertEquals(listOf(SwitchTagStoreUseCase.Skipped(CardUid("DD"), listOf(5, 6))), plan.skipped)

        val result = switch(h).apply(plan)
        assertTrue(result is SwitchTagStoreUseCase.Result.Switched)
        assertEquals(TagStore.Native, h.settingsRepository.settings.value.trustedTagStore)
        assertEquals(listOf("AA"), h.fakeApi.nativeOf(1))
        assertEquals(listOf("BB"), h.fakeApi.nativeOf(2))
        assertTrue(h.fakeApi.nativeOf(3).isEmpty())
        assertEquals(listOf("EE"), h.fakeApi.nativeOf(7))
        assertEquals(listOf("FF"), h.fakeApi.nativeOf(8))
        assertTrue("card_uids untouched", h.fakeApi.callLog.none { it.startsWith("patchSpool") })
    }

    @Test
    fun `switching again is a no-op`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf("AA"))
        h.useServer("0.27.1")
        switch(h).apply((switch(h).plan(TagStore.Native) as SpoolmanOutcome.Success).data)
        val again = (switch(h).plan(TagStore.Native) as SpoolmanOutcome.Success).data
        assertTrue(again.changes.isEmpty())
    }

    @Test
    fun `switch back to card_uids lines card_uids up, native untouched`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, native = listOf("AA"))                         // add to card_uids
        h.fakeApi.seedSpool(2, native = listOf("BB"))                         // move off 3
        h.fakeApi.seedSpool(3, cardUids = listOf("BB"))
        h.fakeApi.seedSpool(4, cardUids = listOf("0F0F"))                       // card_uids only: kept
        h.useServer("0.27.1", trusted = TagStore.Native)

        val plan = (switch(h).plan(TagStore.CardUids) as SpoolmanOutcome.Success).data
        val result = switch(h).apply(plan)
        assertTrue(result is SwitchTagStoreUseCase.Result.Switched)
        assertEquals(TagStore.CardUids, h.settingsRepository.settings.value.trustedTagStore)
        assertEquals(listOf("AA"), h.fakeApi.cardUidsOf(1))
        assertEquals(listOf("BB"), h.fakeApi.cardUidsOf(2))
        assertTrue(h.fakeApi.cardUidsOf(3).isEmpty())
        assertEquals(listOf("0F0F"), h.fakeApi.cardUidsOf(4))
        assertTrue("native untouched", h.fakeApi.callLog.none { it.startsWith("linkTag") || it.startsWith("unlinkTag") })
    }

    @Test
    fun `a failed write keeps the old setting and lists it`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf("AA"))
        h.useServer("0.27.1", trusted = TagStore.CardUids)
        h.fakeApi.failLinkTag = FakeSpoolmanApi.Failure.Http(500, "boom")
        val plan = (switch(h).plan(TagStore.Native) as SpoolmanOutcome.Success).data
        val result = switch(h).apply(plan) as SwitchTagStoreUseCase.Result.Failed
        assertEquals(listOf("AA #1: boom"), result.failures)
        assertEquals(TagStore.CardUids, h.settingsRepository.settings.value.trustedTagStore)
    }

    @Test
    fun `switch to native is refused on an old server`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.useServer("0.26.1")
        assertTrue(switch(h).plan(TagStore.Native) is SpoolmanOutcome.ParseError)
    }

    @Test
    fun `switch back to card_uids on an old server just switches`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf("AA"))
        h.useServer("0.26.1", trusted = TagStore.Native)
        val plan = (switch(h).plan(TagStore.CardUids) as SpoolmanOutcome.Success).data
        assertTrue(plan.changes.isEmpty())
        assertTrue(switch(h).apply(plan) is SwitchTagStoreUseCase.Result.Switched)
        assertEquals(TagStore.CardUids, h.settingsRepository.settings.value.trustedTagStore)
    }

    @Test
    fun `switch to card_uids creates the card_uids field before the line-up`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, native = listOf("AA"))
        h.useServer("0.27.1", trusted = TagStore.Native)
        h.fakeApi.spoolExtraFields.clear()
        val plan = (switch(h).plan(TagStore.CardUids) as SpoolmanOutcome.Success).data
        assertTrue(switch(h).apply(plan) is SwitchTagStoreUseCase.Result.Switched)
        val log = h.fakeApi.callLog
        val post = log.indexOf("postField(spool,card_uids)")
        assertTrue("field created: $log", post >= 0)
        assertTrue("before the first PATCH: $log", post < log.indexOfFirst { it.startsWith("patchSpool") })
        assertEquals(listOf("AA"), h.fakeApi.cardUidsOf(1))
    }

    @Test
    fun `switch to card_uids with nothing to copy still creates the field`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.useServer("0.27.1", trusted = TagStore.Native)
        val plan = (switch(h).plan(TagStore.CardUids) as SpoolmanOutcome.Success).data
        assertTrue(plan.changes.isEmpty())
        assertTrue(switch(h).apply(plan) is SwitchTagStoreUseCase.Result.Switched)
        assertTrue(h.fakeApi.callLog.contains("postField(spool,card_uids)"))
    }

    @Test
    fun `switch to card_uids stops when the field can't be created`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.useServer("0.27.1", trusted = TagStore.Native)
        h.fakeApi.failPostFieldSpool = FakeSpoolmanApi.Failure.Http(500, "boom")
        val plan = (switch(h).plan(TagStore.CardUids) as SpoolmanOutcome.Success).data
        val result = switch(h).apply(plan) as SwitchTagStoreUseCase.Result.Failed
        assertEquals(listOf("Card UIDs field: boom"), result.failures)
        assertEquals(TagStore.Native, h.settingsRepository.settings.value.trustedTagStore)
    }

    @Test
    fun `switch to native never creates the card_uids field`() = runTest {
        val h = SpoolmanRepositoryHarness(tempFolder)
        h.fakeApi.seedSpool(1, cardUids = listOf("AA"))
        h.useServer("0.27.1", trusted = TagStore.CardUids)
        val plan = (switch(h).plan(TagStore.Native) as SpoolmanOutcome.Success).data
        assertTrue(switch(h).apply(plan) is SwitchTagStoreUseCase.Result.Switched)
        assertTrue(h.fakeApi.callLog.none { it.startsWith("postField") || it.startsWith("listFields") })
    }
}
