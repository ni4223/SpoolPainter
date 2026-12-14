package com.spoolpainter.app.ui.screens.settings

import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.remote.spoolman.NativeTagSupport
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.ExtraCardUidsCodec
import com.spoolpainter.app.domain.usecases.SwitchTagStoreUseCase
import com.spoolpainter.app.support.FakeSettingsRepository
import com.spoolpainter.app.support.FakeSpoolmanRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** U29 D7 / S10: the Tag storage setting and its switch. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTagStoreTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val settings = FakeSettingsRepository()
    private val spoolman = FakeSpoolmanRepository(settings = settings)

    private fun newVm() = SettingsViewModel(
        settings = settings,
        spoolman = spoolman,
        nfcReadLog = com.spoolpainter.app.hardware.nfc.NfcReadLog(),
        switchTagStore = SwitchTagStoreUseCase(spoolman, settings),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun spoolWithCardUid(id: Int, uid: String) = SpoolmanSpool(
        id = id,
        filament = SpoolmanFilament(id = id),
        extra = mapOf("card_uids" to ExtraCardUidsCodec.encode(listOf(CardUid(uid)))),
    )

    @Test
    fun `state carries the server's native tag support`() = runTest(testDispatcher) {
        spoolman.setNativeTagSupport(NativeTagSupport.Supported("0.27.1"))
        val vm = newVm()
        vm.state.launchIn(backgroundScope)
        assertEquals(NativeTagSupport.Supported("0.27.1"), vm.state.value.nativeTagSupport)
        assertEquals(TagStore.CardUids, vm.state.value.trustedTagStore)
    }

    @Test
    fun `the version is checked when Settings opens and after each URL save, not otherwise`() = runTest(testDispatcher) {
        val vm = newVm()
        vm.state.launchIn(backgroundScope)
        assertEquals("not before the screen shows", 0, spoolman.checkServerVersionCalls)
        vm.onShown()
        assertEquals("on open", 1, spoolman.checkServerVersionCalls)
        vm.onUrlSaved("http://nas:7912")
        assertEquals("after a URL save", 2, spoolman.checkServerVersionCalls)
        vm.onCurrencyChanged(com.spoolpainter.app.data.local.Currency.entries.last())
        assertEquals("other settings don't check", 2, spoolman.checkServerVersionCalls)
        vm.onShown()
        assertEquals("every open, the view model outlives the screen", 3, spoolman.checkServerVersionCalls)
    }

    @Test
    fun `versionAnswered - false until the first check answers, and again after a URL save`() = runTest(testDispatcher) {
        val vm = newVm()
        vm.state.launchIn(backgroundScope)
        assertFalse("before the screen shows", vm.state.value.versionAnswered)
        spoolman.checkServerVersionGate = CompletableDeferred()
        vm.onShown()
        assertFalse("while the check is out", vm.state.value.versionAnswered)
        spoolman.checkServerVersionGate!!.complete(Unit)
        assertTrue("after it answers", vm.state.value.versionAnswered)

        spoolman.checkServerVersionGate = CompletableDeferred()
        vm.onUrlSaved("http://nas:7912")
        assertFalse("a new URL asks again", vm.state.value.versionAnswered)
        spoolman.checkServerVersionGate!!.complete(Unit)
        assertTrue("after the new URL answers", vm.state.value.versionAnswered)

        spoolman.checkServerVersionGate = CompletableDeferred()
        vm.onShown()
        assertTrue("a reopen keeps the last answer while it asks", vm.state.value.versionAnswered)
        spoolman.checkServerVersionGate!!.complete(Unit)
    }

    @Test
    fun `picking native asks first, then lines up and switches`() = runTest(testDispatcher) {
        spoolman.setNativeTagSupport(NativeTagSupport.Supported("0.27.1"))
        spoolman.setSpools(listOf(spoolWithCardUid(1, "AA")))
        val vm = newVm()
        vm.state.launchIn(backgroundScope)

        vm.onTagStoreSelected(TagStore.Native)
        val confirm = vm.state.value.tagStoreSwitch as TagStoreSwitchState.Confirm
        assertEquals(1, confirm.plan.changes.size)
        assertEquals(TagStore.CardUids, settings.settings.value.trustedTagStore)
        assertTrue("nothing written before confirm", spoolman.tagStoreWrites.isEmpty())

        vm.onTagStoreSwitchConfirmed()
        val done = vm.state.value.tagStoreSwitch as TagStoreSwitchState.Done
        assertTrue(done.result is SwitchTagStoreUseCase.Result.Switched)
        assertEquals(listOf("add Native #1 AA"), spoolman.tagStoreWrites)
        assertEquals(TagStore.Native, settings.settings.value.trustedTagStore)

        vm.onTagStoreSwitchDismissed()
        assertEquals(TagStoreSwitchState.Idle, vm.state.value.tagStoreSwitch)
    }

    @Test
    fun `cancel changes nothing`() = runTest(testDispatcher) {
        spoolman.setNativeTagSupport(NativeTagSupport.Supported("0.27.1"))
        spoolman.setSpools(listOf(spoolWithCardUid(1, "AA")))
        val vm = newVm()
        vm.state.launchIn(backgroundScope)
        vm.onTagStoreSelected(TagStore.Native)
        vm.onTagStoreSwitchDismissed()
        assertEquals(TagStoreSwitchState.Idle, vm.state.value.tagStoreSwitch)
        assertTrue(spoolman.tagStoreWrites.isEmpty())
        assertEquals(TagStore.CardUids, settings.settings.value.trustedTagStore)
    }

    @Test
    fun `picking native on an old server is refused`() = runTest(testDispatcher) {
        spoolman.setNativeTagSupport(NativeTagSupport.Unsupported("0.22.1"))
        val vm = newVm()
        vm.state.launchIn(backgroundScope)
        vm.onTagStoreSelected(TagStore.Native)
        assertEquals(TagStoreSwitchState.Idle, vm.state.value.tagStoreSwitch)
        assertEquals(TagStore.CardUids, settings.settings.value.trustedTagStore)
    }
}
