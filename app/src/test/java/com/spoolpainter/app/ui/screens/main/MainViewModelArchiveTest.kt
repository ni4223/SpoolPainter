package com.spoolpainter.app.ui.screens.main

import com.spoolpainter.app.data.local.FakeMaterialBrandRepository
import com.spoolpainter.app.data.local.Settings
import com.spoolpainter.app.data.remote.spoolman.SpoolPatchBody
import com.spoolpainter.app.data.remote.spoolman.SpoolmanOutcome
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.usecases.ReadAndPairUseCase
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

/** U40: archiving the selected spool. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelArchiveTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val nfc = FakeNfcRepository()
    private val spoolman = FakeSpoolmanRepository()
    private val settings = FakeSettingsRepository().apply { pushSettings(Settings(url = "http://10.0.0.5:8000")) }
    private val fakeSave = FakeSaveToSpoolmanUseCase(spoolman = spoolman)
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
        createAndPair = FakeCreateAndPairUseCase(nfc = nfc, spoolman = spoolman),
        twoTag = FakeTwoTagUseCase(nfc = nfc, spoolman = spoolman),
        confirmer = FakeMoveOnBindConfirmer(),
        rawWrite = FakeRawWriteUseCase(nfc = nfc),
        vendorUidOnlyPair = FakeVendorUidOnlyPairUseCase(spoolman = spoolman, moveOnBind = moveOnBind),
    )

    private suspend fun MainViewModel.snackbar() = (effects.first() as UiEffect.ShowSnackbar).message

    private val spool = SpoolmanSpool(
        id = 42,
        filament = SpoolmanFilament(
            id = 7, material = "PLA", color_hex = "FF0000", settings_extruder_temp = 200, settings_bed_temp = 50,
        ),
    )
    private val unconfirmed = "Couldn't confirm the archive. Pull down to refresh."

    private fun vmWithSpool(s: SpoolmanSpool = spool): MainViewModel {
        spoolman.setSpools(listOf(s))
        return newVm().also { it.onSpoolSelected(s) }
    }

    @Test fun `nothing is sent until Archive is confirmed, and Cancel sends nothing`() = runTest {
        val vm = vmWithSpool()
        vm.onArchiveTapped()
        assertEquals(ArchiveConfirm(42), vm.archiveConfirm.value)
        vm.onArchiveDismissed()
        assertNull(vm.archiveConfirm.value)
        vm.onArchiveConfirmed()
        assertEquals(0, spoolman.patchSpoolFieldsCalls)
        assertEquals(42, vm.state.value.form.selectedSpoolId)
    }

    @Test fun `confirm sends archived only, clears the form and says so`() = runTest {
        val vm = vmWithSpool()
        vm.onArchiveTapped()
        vm.onArchiveConfirmed()
        assertEquals(42 to SpoolPatchBody(archived = true), spoolman.lastPatchSpoolFields)
        assertNull(vm.state.value.form.selectedSpoolId)
        assertNull(vm.state.value.spoolman.selectedSpoolId)
        assertNull(vm.archiveConfirm.value)
        assertEquals("Spool #42 archived.", vm.snackbar())
    }

    @Test fun `the box stays open until the reply, and a second tap sends nothing`() = runTest {
        val vm = vmWithSpool()
        spoolman.patchSpoolFieldsGate = CompletableDeferred()
        vm.onArchiveTapped()
        vm.onArchiveConfirmed()
        vm.onArchiveConfirmed()
        vm.onArchiveDismissed()
        assertEquals(ArchiveConfirm(42, inFlight = true), vm.archiveConfirm.value)
        assertEquals(1, spoolman.patchSpoolFieldsCalls)
        spoolman.patchSpoolFieldsGate?.complete(Unit)
        assertNull(vm.archiveConfirm.value)
    }

    @Test fun `the spool named in the box is the one archived`() = runTest {
        val vm = vmWithSpool()
        vm.onArchiveTapped()
        vm.onSpoolSelected(spool.copy(id = 43))
        vm.onArchiveConfirmed()
        assertEquals(42, spoolman.lastPatchSpoolFields?.first)
    }

    @Test fun `an error reply shows it and keeps the form`() = runTest {
        val vm = vmWithSpool()
        spoolman.nextPatchSpoolFieldsResult = SpoolmanOutcome.HttpError(404, "No spool")
        vm.onArchiveTapped()
        vm.onArchiveConfirmed()
        assertEquals("Spoolman returned 404: No spool", vm.snackbar())
        assertEquals(42, vm.state.value.form.selectedSpoolId)
        assertNull(vm.archiveConfirm.value)
    }

    @Test fun `no usable reply says it couldn't be confirmed and keeps the form`() = runTest {
        for (outcome in listOf(
            SpoolmanOutcome.NetworkError(java.io.IOException("timeout")),
            SpoolmanOutcome.ParseError(IllegalStateException("empty")),
            SpoolmanOutcome.HttpError(504, "Gateway timeout"),
            SpoolmanOutcome.Success(spool), // the reply still says not archived
        )) {
            val vm = vmWithSpool()
            spoolman.nextPatchSpoolFieldsResult = outcome
            vm.onArchiveTapped()
            vm.onArchiveConfirmed()
            assertEquals(unconfirmed, vm.snackbar())
            assertEquals(42, vm.state.value.form.selectedSpoolId)
        }
    }

    @Test fun `a request that never ends closes the box after the time limit`() = runTest {
        val vm = vmWithSpool()
        spoolman.patchSpoolFieldsGate = CompletableDeferred()
        vm.onArchiveTapped()
        vm.onArchiveConfirmed()
        testScheduler.advanceTimeBy(vm.writeTimeoutMs + 1)
        assertNull(vm.archiveConfirm.value)
        assertEquals(unconfirmed, vm.snackbar())
        assertEquals(42, vm.state.value.form.selectedSpoolId)
    }

    @Test fun `no archive during a Save, for a new spool, or for an archived one`() = runTest {
        fakeSave.gate = CompletableDeferred()
        val vm = vmWithSpool()
        vm.onSaveTapped()
        assertTrue(vm.saveInFlight.value)
        vm.onArchiveTapped()
        assertNull(vm.archiveConfirm.value)
        fakeSave.gate?.complete(Unit)

        val fresh = newVm()
        assertNull(fresh.state.value.archivableSpoolId)
        fresh.onArchiveTapped()
        assertNull(fresh.archiveConfirm.value)

        val archived = vmWithSpool(spool.copy(archived = true))
        assertNull(archived.state.value.archivableSpoolId)
        archived.onArchiveTapped()
        assertNull(archived.archiveConfirm.value)
        assertFalse(archived.state.value.form.selectedSpoolId == null)
    }
}
