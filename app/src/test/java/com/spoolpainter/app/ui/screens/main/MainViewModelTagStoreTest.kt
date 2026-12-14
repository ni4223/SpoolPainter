package com.spoolpainter.app.ui.screens.main

import app.cash.turbine.test
import com.spoolpainter.app.data.local.FakeMaterialBrandRepository
import com.spoolpainter.app.data.local.Settings
import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.remote.spoolman.NativeTagSupport
import com.spoolpainter.app.data.remote.spoolman.SpoolmanOutcome
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.models.SpoolmanTag
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.ExtraCardUidsCodec
import com.spoolpainter.app.domain.primitives.NfcResult
import com.spoolpainter.app.domain.primitives.TagClassification
import com.spoolpainter.app.domain.usecases.ReadAndPairUseCase
import com.spoolpainter.app.support.FakeCreateAndPairUseCase
import com.spoolpainter.app.support.FakeMoveOnBindConfirmer
import com.spoolpainter.app.support.FakeMoveOnBindUseCase
import com.spoolpainter.app.support.FakeNfcRepository
import com.spoolpainter.app.support.FakeRawWriteUseCase
import com.spoolpainter.app.support.FakeSaveToSpoolmanUseCase
import com.spoolpainter.app.support.FakeSettingsRepository
import com.spoolpainter.app.support.FakeSpoolmanRepository
import com.spoolpainter.app.support.FakeTwoTagUseCase
import com.spoolpainter.app.support.FakeVendorUidOnlyPairUseCase
import com.spoolpainter.app.ui.common.UiEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** U29 S12e: a Read and a picked spool use the one list picked in Settings,
 *  with no version check and no fallback; an old server's error shows as is. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTagStoreTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val nfc = FakeNfcRepository()
    private val settings = FakeSettingsRepository()
    private val spoolman = FakeSpoolmanRepository(settings = settings)
    private val createAndPair = FakeCreateAndPairUseCase(nfc = nfc, spoolman = spoolman)
    private val saveToSpoolman = FakeSaveToSpoolmanUseCase(spoolman = spoolman)
    private val twoTag = FakeTwoTagUseCase(nfc = nfc, spoolman = spoolman)
    private val confirmer = FakeMoveOnBindConfirmer()
    private val moveOnBind = FakeMoveOnBindUseCase()
    private val rawWrite = FakeRawWriteUseCase(nfc = nfc)
    private val vendorUidOnlyPair = FakeVendorUidOnlyPairUseCase(spoolman = spoolman, moveOnBind = moveOnBind)
    private val materialBrandRepo = FakeMaterialBrandRepository()

    private val uid = CardUid("04A2B3C4")
    private fun spool(id: Int) = SpoolmanSpool(id = id, filament = SpoolmanFilament(id = id, material = "PLA"))

    private fun newVm(): MainViewModel = MainViewModel(
        nfc = nfc,
        spoolman = spoolman,
        settings = settings,
        materialBrandRepo = materialBrandRepo,
        readAndPair = ReadAndPairUseCase(nfc, spoolman),
        saveToSpoolman = saveToSpoolman,
        createAndPair = createAndPair,
        twoTag = twoTag,
        confirmer = confirmer,
        rawWrite = rawWrite,
        vendorUidOnlyPair = vendorUidOnlyPair,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun app.cash.turbine.ReceiveTurbine<UiEffect>.awaitSnackbar(text: String) {
        repeat(5) {
            val e = awaitItem()
            if (e == UiEffect.ShowSnackbar(text)) return
        }
        throw AssertionError("no snackbar \"$text\"")
    }

    /** #7 holds AA in card_uids and BB as a Spoolman native tag. */
    private val twoLists = SpoolmanSpool(
        id = 7,
        filament = SpoolmanFilament(id = 7, material = "PLA"),
        extra = mapOf("card_uids" to ExtraCardUidsCodec.encode(listOf(CardUid("AA")))),
        tags = listOf(SpoolmanTag(uid = "BB")),
    )

    private fun useNative(support: NativeTagSupport = NativeTagSupport.Supported("0.27.1")) {
        settings.pushSettings(Settings(url = "http://nas:7912", trustedTagStore = TagStore.Native))
        spoolman.setNativeTagSupport(support)
    }

    @Test
    fun `a read shows the spool the list in use found`() = runTest {
        useNative()
        val vm = newVm()
        spoolman.nextFindSpoolsByCardUidResult = SpoolmanOutcome.Success(listOf(spool(137)))
        nfc.setBufferedTap(NfcResult.Success(uid, TagClassification.Blank))
        vm.onReadTapped()
        assertEquals(uid, spoolman.lastFindUid)
        assertEquals(137, vm.state.value.spoolman.selectedSpoolId)
        assertNull(vm.state.value.ambiguity)
    }

    @Test
    fun `picking a spool on card_uids takes its tag ID from card_uids`() = runTest {
        settings.pushSettings(Settings(url = "http://nas:7912"))
        spoolman.setNativeTagSupport(NativeTagSupport.Supported("0.27.1"))
        val vm = newVm()
        vm.onSpoolSelected(twoLists)
        assertEquals(CardUid("AA"), vm.state.value.form.cardUid)
    }

    @Test
    fun `picking a spool on native takes its tag ID from native tags`() = runTest {
        useNative()
        val vm = newVm()
        vm.onSpoolSelected(twoLists)
        assertEquals(CardUid("BB"), vm.state.value.form.cardUid)
    }

    @Test
    fun `picking a spool on native with a card_uids link only shows no tag ID`() = runTest {
        useNative()
        val vm = newVm()
        vm.onSpoolSelected(twoLists.copy(tags = emptyList()))
        assertNull(vm.state.value.form.cardUid)
    }

    @Test
    fun `native picked - the form uses native tags, whatever version was last seen`() = runTest {
        for (support in listOf(NativeTagSupport.Unsupported("0.22.1"), NativeTagSupport.Unknown)) {
            useNative(support)
            val vm = newVm()
            vm.onSpoolSelected(twoLists)
            assertEquals("$support", CardUid("BB"), vm.state.value.form.cardUid)
        }
    }

    @Test
    fun `a Read adds no tag-list notice of its own, whatever the version`() = runTest {
        val cases = listOf(
            TagStore.Native to NativeTagSupport.Unsupported("0.22.1"),
            TagStore.Native to NativeTagSupport.Unknown,
            TagStore.CardUids to NativeTagSupport.Unsupported("0.22.1"),
        )
        for ((picked, support) in cases) {
            settings.pushSettings(Settings(url = "http://nas:7912", trustedTagStore = picked))
            spoolman.setNativeTagSupport(support)
            val vm = newVm()
            spoolman.nextFindSpoolsByCardUidResult = SpoolmanOutcome.Success(listOf(spool(137)))
            vm.effects.test {
                nfc.setBufferedTap(NfcResult.Success(uid, TagClassification.Blank))
                vm.onReadTapped()
                val items = cancelAndConsumeRemainingEvents()
                assertTrue("$picked $support: $items", items.none { it.toString().contains("0.27") })
                assertTrue("$picked $support: $items", items.none { it.toString().contains("Spoolman version") })
            }
            assertEquals(137, vm.state.value.spoolman.selectedSpoolId)
        }
    }

    @Test
    fun `native picked on an old server - the Read shows Spoolman's error`() = runTest {
        useNative(NativeTagSupport.Unsupported("0.22.1"))
        val vm = newVm()
        val text = "Spoolman's tag search returned 138 spools for one tag. " +
            "Spoolman native tags need Spoolman 0.27 or newer. Select Card UIDs in Settings."
        spoolman.nextFindSpoolsByCardUidResult = SpoolmanOutcome.ParseError(IllegalStateException(text))
        vm.effects.test {
            nfc.setBufferedTap(NfcResult.Success(uid, TagClassification.Blank))
            vm.onReadTapped()
            awaitSnackbar(text)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
