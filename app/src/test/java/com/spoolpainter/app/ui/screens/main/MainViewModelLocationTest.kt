package com.spoolpainter.app.ui.screens.main

import com.spoolpainter.app.data.local.FakeMaterialBrandRepository
import com.spoolpainter.app.data.local.Settings
import com.spoolpainter.app.data.remote.spoolman.FilamentPatchResult
import com.spoolpainter.app.data.remote.spoolman.SpoolmanOutcome
import com.spoolpainter.app.domain.models.OpenSpoolPayload
import com.spoolpainter.app.domain.models.Brand
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.models.SpoolmanVendor
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.NfcResult
import com.spoolpainter.app.domain.primitives.TagClassification
import com.spoolpainter.app.domain.usecases.CreateAndPairResult
import com.spoolpainter.app.domain.usecases.ReadAndPairUseCase
import com.spoolpainter.app.domain.usecases.SaveToSpoolmanResult
import com.spoolpainter.app.domain.usecases.SaveToSpoolmanUseCase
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** U39: the Location picker, and what is dropped together with a spool. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelLocationTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val nfc = FakeNfcRepository()
    private val spoolman = FakeSpoolmanRepository()
    private val settings = FakeSettingsRepository().apply { pushSettings(Settings(url = "http://10.0.0.5:8000")) }
    private val fakeSave = FakeSaveToSpoolmanUseCase(spoolman = spoolman)
    private val fakeWrite = FakeCreateAndPairUseCase(nfc = nfc, spoolman = spoolman)
    private val moveOnBind = FakeMoveOnBindUseCase()

    @Before fun setUp() = Dispatchers.setMain(testDispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun newVm(save: SaveToSpoolmanUseCase = fakeSave): MainViewModel = MainViewModel(
        nfc = nfc,
        spoolman = spoolman,
        settings = settings,
        materialBrandRepo = FakeMaterialBrandRepository(),
        readAndPair = ReadAndPairUseCase(nfc, spoolman),
        saveToSpoolman = save,
        createAndPair = fakeWrite,
        twoTag = FakeTwoTagUseCase(nfc = nfc, spoolman = spoolman),
        confirmer = FakeMoveOnBindConfirmer(),
        rawWrite = FakeRawWriteUseCase(nfc = nfc),
        vendorUidOnlyPair = FakeVendorUidOnlyPairUseCase(spoolman = spoolman, moveOnBind = moveOnBind),
    )

    private suspend fun MainViewModel.snackbar() = (effects.first() as UiEffect.ShowSnackbar).message

    private val filament = SpoolmanFilament(
        id = 7,
        material = "PLA",
        vendor = SpoolmanVendor(id = 1, name = "Polymaker"),
        color_hex = "FF0000",
        settings_extruder_temp = 200,
        settings_bed_temp = 50,
        spool_weight = 193f,
    )
    private val spool = SpoolmanSpool(id = 42, filament = filament, location = "Box 1", spool_weight = 900f)

    private val MainViewModel.form get() = state.value.form

    private fun vmWithSpool(save: SaveToSpoolmanUseCase = fakeSave): MainViewModel {
        spoolman.setSpools(listOf(spool))
        return newVm(save).also { it.onSpoolSelected(spool) }
    }

    @Test fun `the list is trimmed, unique, sorted and without blanks`() = runTest {
        val vm = newVm()
        assertEquals(emptyList<String>(), vm.locations.value)
        spoolman.setSpools(
            listOf("shelf b", " Box 1 ", null, "", "  ", "Box 1", "Attic")
                .mapIndexed { i, l -> spool.copy(id = i, location = l, archived = i == 6) },
        )
        assertEquals(listOf("Attic", "Box 1", "shelf b"), vm.locations.value)
    }

    @Test fun `X on Spool drops the location and the spool's own empty weight`() = runTest {
        val vm = vmWithSpool()
        assertEquals(900f, vm.form.emptySpoolWeightG)
        vm.onSpoolSelected(null)
        assertNull(vm.form.location)
        assertNull(vm.form.prefilledLocation)
        assertEquals(193f, vm.form.emptySpoolWeightG)
        assertNull(vm.form.selectedSpoolId)
        assertEquals(7, vm.form.selectedFilamentId)
    }

    @Test fun `X on Filament drops the location and the spool's own empty weight`() = runTest {
        val vm = vmWithSpool()
        vm.onLocationOtherPicked()
        vm.onLocationTyped("Box 9")
        vm.onFilamentSelected(null)
        assertNull(vm.form.location)
        assertFalse(vm.form.locationIsCustom)
        assertEquals(193f, vm.form.emptySpoolWeightG)
    }

    @Test fun `picking a filament while a spool is selected drops its location`() = runTest {
        val vm = vmWithSpool()
        vm.onFilamentSelected(filament)
        assertNull(vm.form.location)
    }

    @Test fun `an unreadable vendor tag drops the spool and its location`() = runTest {
        val vm = vmWithSpool()
        nfc.setBufferedTap(NfcResult.Success(CardUid("04A2B3C4"), TagClassification.Vendor("vendor-encrypted")))
        vm.onReadTapped()
        assertNull(vm.form.selectedSpoolId)
        assertNull(vm.form.location)
        assertEquals(193f, vm.form.emptySpoolWeightG)
    }

    @Test fun `a dropped spool's weights don't carry over to the next one`() = runTest {
        for (drop in listOf<(MainViewModel) -> Unit>({ it.onSpoolSelected(null) }, { it.onFilamentSelected(null) })) {
            // No default to fall back to, so Measured could not be worked out.
            val bare = spool.copy(filament = filament.copy(spool_weight = null), remaining_weight = 500f, initial_weight = 1000f)
            spoolman.setSpools(listOf(bare))
            val vm = newVm().also { it.onSpoolSelected(bare) }
            vm.onActiveWeightChanged("950")
            drop(vm)
            assertNull(vm.form.measuredEntry)
            assertNull(vm.form.remainingWeightG)
            assertNull(vm.form.initialWeightG)
            assertNull(vm.form.emptySpoolWeightG)
            assertNull(vm.form.saveBlocker)
        }
    }

    @Test fun `a late Save reply leaves a spool picked meanwhile alone`() = runTest {
        for (result in listOf(
            SaveToSpoolmanResult.NoChanges(42),
            SaveToSpoolmanResult.Success.Saved(42, isNewSpool = false),
        )) {
            val vm = vmWithSpool()
            fakeSave.nextResult = result
            fakeSave.gate = CompletableDeferred()
            vm.onSaveTapped()
            vm.onSpoolSelected(spool.copy(id = 43, location = "Box 3"))
            vm.onLocationPicked("Box 5")
            fakeSave.gate?.complete(Unit)
            assertEquals("$result", 43, vm.form.selectedSpoolId)
            assertEquals("$result", 43, vm.state.value.spoolman.selectedSpoolId)
            assertEquals("$result", "Box 5", vm.form.location)
            assertEquals("$result", "Box 3", vm.form.prefilledLocation)
        }
    }

    @Test fun `Clear and Read wait for a running Save`() = runTest {
        val vm = vmWithSpool()
        fakeSave.gate = CompletableDeferred()
        vm.onSaveTapped()
        vm.onClearTapped()
        vm.onReadTapped()
        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
        assertEquals(42, vm.form.selectedSpoolId)
        fakeSave.gate?.complete(Unit)
        vm.onClearTapped()
        assertNull(vm.form.selectedSpoolId)
    }

    @Test fun `another server address drops the selected spool but not a typed form`() = runTest {
        val vm = vmWithSpool()
        settings.pushSettings(Settings(url = "http://other:8000"))
        assertNull(vm.form.selectedSpoolId)
        assertNull(vm.form.selectedFilamentId)

        vm.onLocationPicked("Box 2")
        settings.pushSettings(Settings(url = "http://third:8000"))
        assertEquals("Box 2", vm.form.location)
    }

    @Test fun `another server address stops a running Save`() = runTest {
        spoolman.setSpools(emptyList())
        val vm = newVm().also {
            it.onBrandPicked(Brand("Polymaker"))
            it.onLocationPicked("Box 2")
        }
        fakeSave.gate = CompletableDeferred()
        vm.onSaveTapped()
        assertTrue(vm.saveInFlight.value)
        settings.pushSettings(Settings(url = "http://other:8000"))
        fakeSave.gate?.complete(Unit)
        assertFalse(vm.saveInFlight.value)
        assertNull(vm.form.selectedSpoolId)
        assertEquals("Box 2", vm.form.location)
    }

    @Test fun `another server address stops a waiting Write, and Clear is off while it waits`() = runTest {
        fakeWrite.nextDelayMs = 5_000
        fakeWrite.nextResult = CreateAndPairResult.Cancelled("timeout", spoolId = 42)
        val vm = vmWithSpool()
        vm.onWriteTapped()
        assertEquals(ActiveFlow.WritingForPair, vm.state.value.activeFlow)
        assertFalse(vm.canClear.value)
        settings.pushSettings(Settings(url = "http://other:8000"))
        testScheduler.advanceTimeBy(6_000)
        assertEquals(ActiveFlow.Idle, vm.state.value.activeFlow)
        assertNull(vm.form.selectedSpoolId)
    }

    @Test fun `an edit made during a Save is still unsaved after it`() = runTest {
        val vm = vmWithSpool()
        vm.onEmptySpoolWeightChanged("800")
        fakeSave.nextResult = SaveToSpoolmanResult.Success.Saved(42, isNewSpool = false)
        fakeSave.gate = CompletableDeferred()
        vm.onSaveTapped()
        vm.onEmptySpoolWeightChanged("700")
        fakeSave.gate?.complete(Unit)
        assertEquals(700f, vm.form.emptySpoolWeightG)
        assertEquals(800f, vm.form.prefilledEmptySpoolWeightG)
    }

    @Test fun `an empty weight the user changed is kept when the spool is dropped`() = runTest {
        val vm = vmWithSpool()
        vm.onEmptySpoolWeightChanged("250")
        vm.onSpoolSelected(null)
        assertEquals(250f, vm.form.emptySpoolWeightG)
    }

    @Test fun `with no spool selected a location survives picking and dropping a filament`() = runTest {
        val vm = newVm()
        vm.onLocationPicked("Box 2")
        vm.onFilamentSelected(filament)
        assertEquals("Box 2", vm.form.location)
        vm.onFilamentSelected(null)
        assertEquals("Box 2", vm.form.location)

        vm.onLocationOtherPicked()
        vm.onLocationTyped("New box")
        vm.onFilamentSelected(filament)
        assertEquals("New box", vm.form.location)
        assertTrue(vm.form.locationIsCustom)
    }

    @Test fun `a refresh keeps a picked location and an open Other`() = runTest {
        val vm = vmWithSpool()
        vm.onLocationPicked("Box 2")
        spoolman.setSpools(listOf(spool.copy(location = "Box 3")))
        assertEquals("Box 2", vm.form.location)

        // No stored location, so only the open Other marks the form as edited.
        val none = spool.copy(location = null)
        spoolman.setSpools(listOf(none))
        vm.onSpoolSelected(none)
        vm.onLocationOtherPicked()
        spoolman.setSpools(listOf(spool.copy(location = "Box 4")))
        assertTrue(vm.form.locationIsCustom)
        assertNull(vm.form.location)
    }

    @Test fun `picking Other again keeps the typed name`() = runTest {
        val vm = newVm()
        vm.onLocationOtherPicked()
        vm.onLocationTyped("New box")
        vm.onLocationOtherPicked()
        assertEquals("New box", vm.form.location)
    }

    @Test fun `reading a tag with data keeps a new spool's location, not a selected spool's`() = runTest {
        val payload = OpenSpoolPayload(
            type = "PLA", colorHex = "FF0000", brand = "Polymaker", minTemp = "200", maxTemp = "220",
        )
        for (tag in listOf(
            TagClassification.Vendor("Bambu", parsedHint = payload),
            TagClassification.OpenSpool(payload),
        )) {
            nfc.setBufferedTap(NfcResult.Success(CardUid("04A2B3C4"), tag))
            val fresh = newVm()
            fresh.onLocationPicked("Box 2")
            fresh.onReadTapped()
            assertEquals("$tag", "Polymaker", fresh.form.brand?.name)
            assertEquals("$tag", "Box 2", fresh.form.location)

            nfc.setBufferedTap(NfcResult.Success(CardUid("04A2B3C4"), tag))
            val withSpool = vmWithSpool()
            withSpool.onReadTapped()
            assertNull("$tag", withSpool.form.selectedSpoolId)
            assertNull("$tag", withSpool.form.location)
        }
    }

    @Test fun `Other left empty shows the stored location again after Save, changed or not`() = runTest {
        for (result in listOf(
            SaveToSpoolmanResult.NoChanges(42),
            SaveToSpoolmanResult.Success.Saved(42, isNewSpool = false),
        )) {
            val vm = vmWithSpool()
            fakeSave.nextResult = result
            vm.onLocationOtherPicked()
            assertTrue("an empty Other must not block Save", vm.canSave.value)
            vm.onSaveTapped()
            assertEquals("$result", "Box 1", vm.form.location)
            assertFalse("$result", vm.form.locationIsCustom)
        }
    }

    @Test fun `a new location typed with spaces is saved once`() = runTest {
        spoolman.nextApplyOverridesToFilamentOfSpoolResult =
            SpoolmanOutcome.Success(FilamentPatchResult(filament, wrote = false))
        val vm = vmWithSpool(SaveToSpoolmanUseCase(spoolman))
        vm.onLocationOtherPicked()
        vm.onLocationTyped(" New box ")
        vm.onSaveTapped()
        assertEquals("New box", spoolman.lastPatchSpoolFields?.second?.location)
        assertEquals("New box", vm.form.location)
        assertFalse(vm.form.locationIsCustom)
        assertEquals("Updated spool #42.", vm.snackbar())

        vm.onSaveTapped()
        assertEquals(1, spoolman.patchSpoolFieldsCalls)
        assertEquals("No changes to save for spool #42.", vm.snackbar())
    }

    @Test fun `a failed Save keeps the typed location`() = runTest {
        val vm = vmWithSpool()
        fakeSave.nextResult = SaveToSpoolmanResult.Failed(
            SpoolmanOutcome.HttpError(500, "down"),
        )
        vm.onLocationOtherPicked()
        vm.onLocationTyped("New box")
        vm.onSaveTapped()
        assertEquals("New box", vm.form.location)
        assertEquals("Box 1", vm.form.prefilledLocation)
    }

    @Test fun `typing stops at Spoolman's 64 characters`() = runTest {
        val vm = newVm()
        vm.onLocationTyped("x".repeat(80))
        assertEquals(64, vm.form.location?.length)
    }

    @Test fun `a location alone makes Clear available, and Clear removes it`() = runTest {
        val vm = newVm()
        assertFalse(vm.canClear.value)
        vm.onLocationPicked("Box 2")
        assertTrue(vm.canClear.value)
        vm.onClearAll()
        assertNull(vm.form.location)
    }
}
