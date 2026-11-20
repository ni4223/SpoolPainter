package com.spoolpainter.app.ui.screens.main

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.spoolpainter.app.data.remote.spoolman.SpoolmanOutcome
import com.spoolpainter.app.domain.models.Brand
import com.spoolpainter.app.domain.models.Material
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.models.SpoolmanTag
import com.spoolpainter.app.domain.models.SpoolmanVendor
import com.spoolpainter.app.domain.models.TempRanges
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.TagClassification
import com.spoolpainter.app.domain.usecases.CreateAndPairResult
import com.spoolpainter.app.domain.usecases.ReadAndPairUseCase
import com.spoolpainter.app.domain.usecases.RepairConfirmRequest
import com.spoolpainter.app.domain.usecases.TwoTagResult
import com.spoolpainter.app.hardware.nfc.TagBuffer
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTwoTagTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val nfc = FakeNfcRepository()
    private val spoolman = FakeSpoolmanRepository()
    private val settings = FakeSettingsRepository()
    private val createAndPair = FakeCreateAndPairUseCase(nfc = nfc, spoolman = spoolman)
    private val saveToSpoolman = FakeSaveToSpoolmanUseCase(spoolman = spoolman)
    private val twoTag = FakeTwoTagUseCase(nfc = nfc, spoolman = spoolman)
    private val confirmer = FakeMoveOnBindConfirmer()
    private val moveOnBind = FakeMoveOnBindUseCase()
    private val rawWrite = FakeRawWriteUseCase(nfc = nfc)
    private val vendorUidOnlyPair = FakeVendorUidOnlyPairUseCase(spoolman = spoolman, moveOnBind = moveOnBind)

    private val sampleUid = CardUid("AABBCCDD")
    private val sampleVendor = SpoolmanVendor(id = 1, name = "Bambu")
    private val sampleSpool = SpoolmanSpool(
        id = 42,
        filament = SpoolmanFilament(
            id = 7, name = "PLA Red", material = "PLA",
            vendor = sampleVendor, color_hex = "FF0000",
        ),
    )

    private val materialBrandRepo = com.spoolpainter.app.data.local.FakeMaterialBrandRepository()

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

    private fun primeFormForWrite(vm: MainViewModel) {
        settings.pushSettings(com.spoolpainter.app.data.local.Settings(url = "http://10.0.0.5:8000"))
        vm.onMaterialPicked(Material("PLA", 190, 220, 55, 65))
        vm.onBrandPicked(Brand("Bambu"))
        vm.onColorHexChanged("FF0000")
        vm.onTempRangesChanged(
            TempRanges(extruderMin = 200, extruderMax = 220, bedMin = 60, bedMax = 60),
        )
        nfc.pushLastSeenTag(TagBuffer(sampleUid, TagClassification.Blank, capturedAtEpochMs = 0L))
    }

    /** See [MainViewModelTest.awaitNonAmbientSnackbar] for rationale. */
    private suspend fun ReceiveTurbine<UiEffect>.awaitNonAmbientSnackbar(): UiEffect.ShowSnackbar {
        val ambient = setOf(
            "Tag detected. Press Read tag to load.",
            "Tag detected. Press Read to load.",
            "Blank tag detected.",
            "Vendor tag. Press Read to load.",
        )
        while (true) {
            val effect = awaitItem() as UiEffect.ShowSnackbar
            if (effect.message in ambient) continue
            return effect
        }
    }

    private fun stagePromptingPairAnother(vm: MainViewModel) {
        primeFormForWrite(vm)
        // U13 — Write requires a saved spool. Pre-select one so onWriteTapped
        // can fire (canWrite gates on spoolman.selectedSpoolId != null).
        spoolman.setSpools(listOf(sampleSpool))
        vm.onSpoolSelected(sampleSpool)
        createAndPair.nextResult = CreateAndPairResult.Success.WrittenAndPaired(
            spoolId = 42, uid = sampleUid, isNewSpool = false,
        )
        vm.onWriteTapped()
    }

    @Before fun setUp() { Dispatchers.setMain(testDispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun `successful first pair transitions to PromptingPairAnother`() = runTest {
        val vm = newVm()
        stagePromptingPairAnother(vm)
        assertTrue(
            "got ${vm.state.value.activeFlow}",
            vm.state.value.activeFlow is ActiveFlow.PromptingPairAnother,
        )
        assertEquals(42, (vm.state.value.activeFlow as ActiveFlow.PromptingPairAnother).spoolId)
    }

    @Test
    fun `onPairAnotherTagAccepted transitions to WritingSecondTag and invokes useCase`() = runTest {
        val vm = newVm()
        stagePromptingPairAnother(vm)

        // Stage a slow result so the WritingSecondTag state is observable.
        twoTag.nextResult = TwoTagResult.Cancelled("delay-stub")
        twoTag.nextDelayMs = 50L
        vm.onPairAnotherTagAccepted()
        // The job is launched, but because nextDelayMs > 0 the use case
        // hasn't returned yet (UnconfinedTestDispatcher will run the prefix
        // up to the suspend point). Assert WritingSecondTag is set.
        assertTrue(
            "got ${vm.state.value.activeFlow}",
            vm.state.value.activeFlow is ActiveFlow.WritingSecondTag,
        )
    }

    @Test
    fun `onPairAnotherTagDismissed preserves form and selection and returns to Idle`() = runTest {
        val vm = newVm()
        stagePromptingPairAnother(vm)

        vm.effects.test {
            vm.onPairAnotherTagDismissed()
            val emission = awaitNonAmbientSnackbar()
            // No card_uids seeded on the sample spool → count 0 → bare prefix.
            assertEquals("Tag written and paired.", emission.message)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
        // UI-06 + UI-10: form and spool selection are both preserved.
        assertNotNull(vm.state.value.form.material)
        assertNotNull(vm.state.value.form.selectedSpoolId)
        assertNotNull(vm.state.value.spoolman.selectedSpoolId)
    }

    @Test
    fun `applyTwoTagResult Success preserves form and selection and emits Paired snackbar`() = runTest {
        val vm = newVm()
        stagePromptingPairAnother(vm)
        twoTag.nextResult = TwoTagResult.Success.SecondTagPaired(spoolId = 42, uid = CardUid("11223344"))

        vm.effects.test {
            vm.onPairAnotherTagAccepted()
            val emission = awaitNonAmbientSnackbar()
            // UI-44: no card_uids seeded on the sample spool → count 0 → bare
            // prefix. See the dedicated count tests below for the count copy.
            assertEquals("Tag written and paired.", emission.message)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
        // UI-06 + UI-10: form and selection both preserved.
        assertNotNull(vm.state.value.form.material)
        assertNotNull(vm.state.value.form.selectedSpoolId)
        assertNotNull(vm.state.value.spoolman.selectedSpoolId)
    }

    @Test
    fun `UI-44 dismiss with one tag reports actual card_uids count from Spoolman`() = runTest {
        val vm = newVm()
        // Seed the target spool with 2 UIDs already in extra.card_uids so the
        // end-of-pairing snackbar reports the true total, not just this flow.
        val paired = sampleSpool.copy(
            extra = mapOf("card_uids" to "\"AABBCCDD,11223344\""),
        )
        primeFormForWrite(vm)
        spoolman.setSpools(listOf(paired))
        vm.onSpoolSelected(paired)
        createAndPair.nextResult = CreateAndPairResult.Success.WrittenAndPaired(
            spoolId = 42, uid = sampleUid, isNewSpool = false,
        )
        vm.onWriteTapped()

        vm.effects.test {
            vm.onPairAnotherTagDismissed()
            val emission = awaitNonAmbientSnackbar()
            assertEquals(
                "Tag written and paired. This spool now has 2 tags.",
                emission.message,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `UI-44 single-tag spool uses singular tag in count suffix`() = runTest {
        val vm = newVm()
        val paired = sampleSpool.copy(extra = mapOf("card_uids" to "\"AABBCCDD\""))
        primeFormForWrite(vm)
        spoolman.setSpools(listOf(paired))
        vm.onSpoolSelected(paired)
        createAndPair.nextResult = CreateAndPairResult.Success.WrittenAndPaired(
            spoolId = 42, uid = sampleUid, isNewSpool = false,
        )
        vm.onWriteTapped()

        vm.effects.test {
            vm.onPairAnotherTagDismissed()
            val emission = awaitNonAmbientSnackbar()
            assertEquals("Tag written and paired. This spool now has 1 tag.", emission.message)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `UI-44 vendor pair dismiss uses Vendor tag linked prefix not written`() = runTest {
        val vm = newVm()
        // Vendor tags are UID-mapped only (no NDEF write), so the prefix must
        // say "Vendor tag linked." rather than claiming a write.
        val paired = sampleSpool.copy(extra = mapOf("card_uids" to "\"AABBCCDD\""))
        primeFormForWrite(vm)
        spoolman.setSpools(listOf(paired))
        vm.onSpoolSelected(paired)
        createAndPair.nextResult = CreateAndPairResult.Success.WrittenAndPaired(
            spoolId = 42, uid = sampleUid, isNewSpool = false, isVendorPair = true,
        )
        vm.onWriteTapped()

        vm.effects.test {
            vm.onPairAnotherTagDismissed()
            val emission = awaitNonAmbientSnackbar()
            assertEquals("Vendor tag linked. This spool now has 1 tag.", emission.message)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `UI-44 both tags paired appends count suffix`() = runTest {
        val vm = newVm()
        val paired = sampleSpool.copy(
            extra = mapOf("card_uids" to "\"AABBCCDD,11223344\""),
        )
        primeFormForWrite(vm)
        spoolman.setSpools(listOf(paired))
        vm.onSpoolSelected(paired)
        createAndPair.nextResult = CreateAndPairResult.Success.WrittenAndPaired(
            spoolId = 42, uid = sampleUid, isNewSpool = false,
        )
        vm.onWriteTapped()
        twoTag.nextResult = TwoTagResult.Success.SecondTagPaired(spoolId = 42, uid = CardUid("11223344"))

        vm.effects.test {
            vm.onPairAnotherTagAccepted()
            val emission = awaitNonAmbientSnackbar()
            assertEquals("Tag written and paired. This spool now has 2 tags.", emission.message)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `UI-44 tags-only spool counts native tags`() = runTest {
        // NATIVE_ONLY reality: no extra.card_uids mirror, the paired UIDs
        // live exclusively in the native spool.tags list (server >= 0.27).
        val vm = newVm()
        val nativeOnly = sampleSpool.copy(
            tags = listOf(
                SpoolmanTag(uid = "AABBCCDD", added = "2026-01-01T00:00:00Z"),
                SpoolmanTag(uid = "11223344", added = "2026-01-02T00:00:00Z"),
            ),
        )
        primeFormForWrite(vm)
        spoolman.setSpools(listOf(nativeOnly))
        vm.onSpoolSelected(nativeOnly)
        createAndPair.nextResult = CreateAndPairResult.Success.WrittenAndPaired(
            spoolId = 42, uid = sampleUid, isNewSpool = false,
        )
        vm.onWriteTapped()

        vm.effects.test {
            vm.onPairAnotherTagDismissed()
            val emission = awaitNonAmbientSnackbar()
            assertEquals(
                "Tag written and paired. This spool now has 2 tags.",
                emission.message,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `UI-44 overlapping card_uids and tags counts deduped union`() = runTest {
        // BOTH mode with one UID present in both sources: the count is the
        // deduped union (2 legacy + 1 native-only = 3), not the naive sum.
        val vm = newVm()
        val bothSources = sampleSpool.copy(
            extra = mapOf("card_uids" to "\"AABBCCDD,11223344\""),
            tags = listOf(SpoolmanTag(uid = "AABBCCDD"), SpoolmanTag(uid = "CAFEBABE")),
        )
        primeFormForWrite(vm)
        spoolman.setSpools(listOf(bothSources))
        vm.onSpoolSelected(bothSources)
        createAndPair.nextResult = CreateAndPairResult.Success.WrittenAndPaired(
            spoolId = 42, uid = sampleUid, isNewSpool = false,
        )
        vm.onWriteTapped()

        vm.effects.test {
            vm.onPairAnotherTagDismissed()
            val emission = awaitNonAmbientSnackbar()
            assertEquals(
                "Tag written and paired. This spool now has 3 tags.",
                emission.message,
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `applyTwoTagResult VendorTagRejected reroutes to vendor pair flow`() = runTest {
        // Per U7: when the second tag is vendor-classified, instead of
        // surfacing a snackbar we re-route through the vendor UID-only pair
        // flow against the same spool. Form preserved; transitions through
        // PairingVendorUidOnly back to Idle.
        val vm = newVm()
        stagePromptingPairAnother(vm)
        twoTag.nextResult = TwoTagResult.VendorTagRejected(CardUid("11223344"))
        vendorUidOnlyPair.nextResult = com.spoolpainter.app.domain.usecases.VendorUidOnlyPairResult.Success.UidPaired(
            spoolId = 42, uid = CardUid("11223344"), isNewSpool = false,
        )

        vm.onPairAnotherTagAccepted()

        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
        assertNotNull(vm.state.value.form.material)
        // Vendor use-case was invoked once.
        assertEquals(1, vendorUidOnlyPair.invokeCalls)
    }

    @Test
    fun `re-routed vendor pair is cancellable via the Write toggle`() = runTest {
        // The re-route launch is stored in writeJob (superseding the
        // completing two-tag job) so the PairingVendorUidOnly escape hatch
        // actually reaches it — without this, the second-tag flow wedged with
        // no user-facing Cancel.
        val vm = newVm()
        stagePromptingPairAnother(vm)
        twoTag.nextResult = TwoTagResult.VendorTagRejected(CardUid("11223344"))
        vendorUidOnlyPair.nextResult = com.spoolpainter.app.domain.usecases.VendorUidOnlyPairResult.Cancelled("delay-stub")
        vendorUidOnlyPair.nextDelayMs = 50L

        vm.onPairAnotherTagAccepted()
        assertEquals(ActiveFlow.PairingVendorUidOnly, vm.state.value.activeFlow)
        assertTrue(vm.isWriteCancellable.value)

        vm.onWriteTapped() // Cancel toggle
        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
    }

    @Test
    fun `re-routed vendor pair throwing returns activeFlow to Idle instead of wedging`() = runTest {
        // Wedge regression for the re-route site: the old MoveOnBindConfirmer
        // check() throw (vendor tag already bound to another spool →
        // move-on-bind) killed this coroutine with activeFlow stranded in
        // PairingVendorUidOnly — both buttons dead until restart.
        val vm = newVm()
        stagePromptingPairAnother(vm)
        twoTag.nextResult = TwoTagResult.VendorTagRejected(CardUid("11223344"))
        vendorUidOnlyPair.nextThrowable = IllegalStateException("another request is already pending")

        vm.effects.test {
            vm.onPairAnotherTagAccepted()
            val emission = awaitNonAmbientSnackbar()
            assertEquals("Something went wrong. Please try again.", emission.message)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
        assertTrue("canWrite should re-enable after the catch", vm.canWrite.value)
    }

    @Test
    fun `applyTwoTagResult MoveOnBindPartial emits partial snackbar with spool id`() = runTest {
        val vm = newVm()
        stagePromptingPairAnother(vm)
        twoTag.nextResult = TwoTagResult.MoveOnBindPartial(
            uid = CardUid("11223344"),
            partiallyModifiedSpoolId = 7,  // unchanged in TwoTagResult.MoveOnBindPartial
            reason = "boom",
        )

        vm.effects.test {
            vm.onPairAnotherTagAccepted()
            val emission = awaitNonAmbientSnackbar()
            assertTrue("got: ${emission.message}", emission.message.contains("#7"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `confirmer pendingRequest emission transitions to AwaitingRepairConfirmation`() = runTest {
        val vm = newVm()
        // Bare VM (no flow active). When confirmer publishes a request, VM
        // transitions to AwaitingRepairConfirmation.
        confirmer.emitPending(
            RepairConfirmRequest(others = listOf(sampleSpool), targetSpoolId = 99, uid = sampleUid),
        )
        assertTrue(
            "got ${vm.state.value.activeFlow}",
            vm.state.value.activeFlow is ActiveFlow.AwaitingRepairConfirmation,
        )
        val flow = vm.state.value.activeFlow as ActiveFlow.AwaitingRepairConfirmation
        assertEquals(sampleUid, flow.uid)
        assertEquals(99, flow.targetSpoolId)
    }

    @Test
    fun `onRepairResult forwards to confirmer submitResult`() = runTest {
        val vm = newVm()
        vm.onRepairResult(true)
        assertEquals(1, confirmer.submitCalls)
        assertEquals(true, confirmer.lastSubmitValue)

        vm.onRepairResult(false)
        assertEquals(2, confirmer.submitCalls)
        assertEquals(false, confirmer.lastSubmitValue)
    }

    @Test
    fun `UI-08 AmbiguousOwnership ParseError surfaces friendly copy with spool ids`() = runTest {
        val vm = newVm()
        stagePromptingPairAnother(vm)
        twoTag.nextResult = TwoTagResult.SpoolmanFailed(
            uid = CardUid("11223344"),
            outcome = SpoolmanOutcome.ParseError(
                IllegalStateException("ambiguous ownership: spool ids 7, 8"),
            ),
        )

        vm.effects.test {
            vm.onPairAnotherTagAccepted()
            val emission = awaitNonAmbientSnackbar()
            assertTrue("got: ${emission.message}", emission.message.contains("#7"))
            assertTrue("got: ${emission.message}", emission.message.contains("#8"))
            assertTrue(
                "got: ${emission.message}",
                emission.message.contains("Fix in Spoolman", ignoreCase = true),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `applyTwoTagResult SpoolmanFailed emits human readable snackbar`() = runTest {
        val vm = newVm()
        stagePromptingPairAnother(vm)
        twoTag.nextResult = TwoTagResult.SpoolmanFailed(
            uid = CardUid("11223344"),
            outcome = SpoolmanOutcome.HttpError(500, "boom"),
        )

        vm.effects.test {
            vm.onPairAnotherTagAccepted()
            val emission = awaitNonAmbientSnackbar()
            assertTrue(emission.message.contains("500"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    // ── U34 / UI-76 — a declined vendor tag must not stay "to map" ──────────

    private val vendorUid = CardUid("11223344")

    /** A Read of a vendor tag: the nfc.state Success collector makes it the
     *  remembered tag (observedTagKind = Vendor), which turns Write into Map tag. */
    private fun stageReadVendorTag(vm: MainViewModel) {
        primeFormForWrite(vm)
        spoolman.setSpools(listOf(sampleSpool, sampleSpool.copy(id = 43)))
        vm.onSpoolSelected(sampleSpool)
        nfc.pushState(
            com.spoolpainter.app.domain.primitives.NfcResult.Success(
                vendorUid, TagClassification.Vendor("MifareClassic"),
            ),
        )
        assertEquals(ObservedTagKind.Vendor, vm.state.value.observedTagKind)
        assertEquals(vendorUid, vm.state.value.observedTagUid)
    }

    private fun assertNoRememberedTag(vm: MainViewModel) {
        assertEquals(ObservedTagKind.None, vm.state.value.observedTagKind)
        assertNull(vm.state.value.observedTagUid)
    }

    @Test
    fun `U34 D1 - declined move on a Pair-another vendor tag leaves no remembered tag`() = runTest {
        val vm = newVm()
        stagePromptingPairAnother(vm)
        twoTag.nextResult = TwoTagResult.VendorTagRejected(vendorUid)
        vendorUidOnlyPair.nextResult =
            com.spoolpainter.app.domain.usecases.VendorUidOnlyPairResult.Cancelled("repair declined")

        vm.onPairAnotherTagAccepted()

        assertEquals(1, vendorUidOnlyPair.invokeCalls)
        assertEquals(vendorUid, vendorUidOnlyPair.lastInput?.observedUid)
        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
        assertNoRememberedTag(vm)
    }

    @Test
    fun `U34 D1 - failed Pair-another vendor link leaves no remembered tag`() = runTest {
        val vm = newVm()
        stagePromptingPairAnother(vm)
        twoTag.nextResult = TwoTagResult.VendorTagRejected(vendorUid)
        vendorUidOnlyPair.nextResult =
            com.spoolpainter.app.domain.usecases.VendorUidOnlyPairResult.SpoolmanFailed(
                vendorUid, SpoolmanOutcome.NetworkError(java.io.IOException("offline")),
            )

        vm.onPairAnotherTagAccepted()

        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
        assertNoRememberedTag(vm)
    }

    @Test
    fun `U34 D2 - Cancel on Move it after Map tag forgets the read vendor tag`() = runTest {
        val vm = newVm()
        stageReadVendorTag(vm)
        vendorUidOnlyPair.nextResult =
            com.spoolpainter.app.domain.usecases.VendorUidOnlyPairResult.Cancelled("repair declined")

        vm.onWriteTapped()

        assertEquals(1, vendorUidOnlyPair.invokeCalls)
        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
        assertNoRememberedTag(vm)
    }

    @Test
    fun `U34 D2 - Spoolman failure or timeout after Map tag keeps the tag for a retry`() = runTest {
        val vm = newVm()
        stageReadVendorTag(vm)
        vendorUidOnlyPair.nextResult =
            com.spoolpainter.app.domain.usecases.VendorUidOnlyPairResult.SpoolmanFailed(
                vendorUid, SpoolmanOutcome.NetworkError(java.io.IOException("offline")),
            )
        vm.onWriteTapped()
        assertEquals(ObservedTagKind.Vendor, vm.state.value.observedTagKind)
        assertEquals(vendorUid, vm.state.value.observedTagUid)

        vendorUidOnlyPair.nextResult =
            com.spoolpainter.app.domain.usecases.VendorUidOnlyPairResult.Cancelled("timeout")
        vm.onWriteTapped()
        assertEquals(2, vendorUidOnlyPair.invokeCalls)
        assertEquals(ObservedTagKind.Vendor, vm.state.value.observedTagKind)
        assertEquals(vendorUid, vm.state.value.observedTagUid)
    }

    @Test
    fun `U34 D3 - the Spool field X forgets the read vendor tag`() = runTest {
        val vm = newVm()
        stageReadVendorTag(vm)

        vm.onSpoolSelected(null)

        assertNoRememberedTag(vm)
    }

    @Test
    fun `U34 - picking another spool from the dropdown keeps the read vendor tag`() = runTest {
        val vm = newVm()
        stageReadVendorTag(vm)

        vm.onSpoolSelected(sampleSpool.copy(id = 43))

        assertEquals(ObservedTagKind.Vendor, vm.state.value.observedTagKind)
        assertEquals(vendorUid, vm.state.value.observedTagUid)
    }
}
