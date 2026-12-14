package com.spoolpainter.app.hardware.nfc

import com.spoolpainter.app.domain.primitives.NfcIntent
import com.spoolpainter.app.domain.primitives.NfcResult
import com.spoolpainter.app.domain.primitives.TagClassification
import com.spoolpainter.app.hardware.nfc.NfcTestSupport.makeTag
import com.spoolpainter.app.hardware.nfc.NfcTestSupport.newRepository
import com.spoolpainter.app.hardware.nfc.NfcTestSupport.samplePayload
import com.spoolpainter.app.hardware.nfc.NfcTestSupport.sampleUid
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U35 / UI-64: a never-formatted NXP NTAG reports `NfcA, MifareUltralight,
 * NdefFormatable`. classify() used to test the Ultralight vendor branch first,
 * so the tag became Vendor and every write was refused before any I/O. The
 * guards pin the chips that must stay Vendor.
 *
 * Read taps classify from [FakeNfcAdapterWrapper.simulateRead]'s techList;
 * write taps classify from the Tag's own techList (no pre-read), so each test
 * sets both to the same shape.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NfcRepositoryBlankNtagTest {

    private suspend fun readClassification(techList: List<String>): TagClassification {
        val wrapper = FakeNfcAdapterWrapper()
        wrapper.simulateRead(sampleUid(), records = null, techList = techList)
        val repo = newRepository(wrapper = wrapper)
        repo.arm(NfcIntent.Read)
        repo.handleTag(makeTag(techList = techList))
        return (repo.state.value as NfcResult.Success).classification
    }

    private suspend fun write(techList: List<String>): Pair<NfcResult, Int> {
        val wrapper = FakeNfcAdapterWrapper()
        wrapper.simulateRead(sampleUid(), records = null, techList = techList)
        val repo = newRepository(wrapper = wrapper)
        repo.arm(NfcIntent.Write(samplePayload()))
        repo.handleTag(makeTag(techList = techList))
        return repo.state.value to wrapper.writeCallCount
    }

    private fun assertVendorRefused(result: NfcResult, writeCalls: Int) {
        val error = result as NfcResult.Error
        assertTrue("got ${error.reason}", error.reason.contains("vendor-tag protected"))
        assertEquals("a vendor chip must never be written", 0, writeCalls)
    }

    @Test
    fun `virgin NTAG reads as Blank`() = runTest {
        assertEquals(TagClassification.Blank, readClassification(TechLists.NTAG_VIRGIN))
    }

    @Test
    fun `virgin NTAG is written`() = runTest {
        val (result, writeCalls) = write(TechLists.NTAG_VIRGIN)
        assertEquals(1, writeCalls)
        assertEquals(
            NfcResult.Success(sampleUid(), TagClassification.OpenSpool(samplePayload())),
            result,
        )
    }

    @Test
    fun `formatted NTAG reads as Blank and is written`() = runTest {
        assertEquals(TagClassification.Blank, readClassification(TechLists.NTAG_FORMATTED))
        val (result, writeCalls) = write(TechLists.NTAG_FORMATTED)
        assertEquals(1, writeCalls)
        assertTrue("got $result", result is NfcResult.Success)
    }

    @Test
    fun `MIFARE Classic with NdefFormatable stays Vendor and is never written`() = runTest {
        assertTrue(readClassification(TechLists.MIFARE_CLASSIC) is TagClassification.Vendor)
        val (result, writeCalls) = write(TechLists.MIFARE_CLASSIC)
        assertVendorRefused(result, writeCalls)
    }

    @Test
    fun `non-NXP Type 2 chip without NDEF stays Vendor and is never written`() = runTest {
        assertTrue(readClassification(TechLists.NON_NXP_T2T) is TagClassification.Vendor)
        val (result, writeCalls) = write(TechLists.NON_NXP_T2T)
        assertVendorRefused(result, writeCalls)
    }

    @Test
    fun `Ultralight with neither Ndef nor NdefFormatable stays Vendor and is never written`() = runTest {
        assertTrue(readClassification(TechLists.ULTRALIGHT_NO_NDEF) is TagClassification.Vendor)
        val (result, writeCalls) = write(TechLists.ULTRALIGHT_NO_NDEF)
        assertVendorRefused(result, writeCalls)
    }
}
