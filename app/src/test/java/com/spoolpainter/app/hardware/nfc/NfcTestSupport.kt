package com.spoolpainter.app.hardware.nfc

import android.nfc.Tag
import com.spoolpainter.app.di.AppScope
import com.spoolpainter.app.domain.models.OpenSpoolPayload
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.OpenSpoolPayloadCodec
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * techLists real Android stacks report (U35 / UI-64). AOSP only adds
 * `MifareUltralight`, and only treats a Type 2 tag as `NdefFormatable`, when
 * UID byte 0 is 0x04 (NXP); see `NfcTag::isMifareUltralight()` and
 * `nativeNfcTag_doIsNdefFormatable()`. Fixtures that skip `NfcA` hide
 * classifier-order bugs, which is how UI-64 got past the suite.
 */
internal object TechLists {
    private const val NFC_A = "android.nfc.tech.NfcA"
    private const val ULTRALIGHT = "android.nfc.tech.MifareUltralight"
    private const val CLASSIC = "android.nfc.tech.MifareClassic"
    private const val NDEF = "android.nfc.tech.Ndef"
    private const val FORMATABLE = "android.nfc.tech.NdefFormatable"

    /** NXP NTAG21x that already has an NDEF capability container. */
    val NTAG_FORMATTED = listOf(NFC_A, ULTRALIGHT, NDEF)

    /** NXP NTAG21x that has never been NDEF-formatted. */
    val NTAG_VIRGIN = listOf(NFC_A, ULTRALIGHT, FORMATABLE)

    /** NXP Ultralight with an unusable capability container: no Ndef, not formatable. */
    val ULTRALIGHT_NO_NDEF = listOf(NFC_A, ULTRALIGHT)

    /** Non-NXP Type 2 chip where Android found no NDEF (Anycubic, UID 0x53…). */
    val NON_NXP_T2T = listOf(NFC_A)

    /** Non-NXP Type 2 chip with an NDEF capability container (Elegoo field report). */
    val NON_NXP_T2T_NDEF = listOf(NFC_A, NDEF)

    /** MIFARE Classic 1K (Bambu / Creality / Snapmaker / QIDI). */
    val MIFARE_CLASSIC = listOf(NFC_A, CLASSIC, FORMATABLE)
}

internal object NfcTestSupport {

    /**
     * Builds a relaxed Tag mock with a non-null UID and a formatted NXP NTAG
     * techList ([TechLists.NTAG_FORMATTED]), so the Writing-state pre-block
     * (which classifies via `tag.techList` directly) treats it as Blank.
     * Tests that need a vendor tag pass a vendor shape from [TechLists].
     */
    fun makeTag(
        idHex: String = "04a1b2c3d4e580",
        techList: List<String> = TechLists.NTAG_FORMATTED,
    ): Tag {
        val tag = mockk<Tag>(relaxed = true)
        every { tag.id } returns idHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        every { tag.techList } returns techList.toTypedArray()
        return tag
    }

    fun samplePayload(spoolId: String? = "42"): OpenSpoolPayload =
        OpenSpoolPayload(
            type = "PLA",
            colorHex = "FFAA00",
            brand = "Polymaker",
            minTemp = "190",
            maxTemp = "220",
            bedMinTemp = "55",
            bedMaxTemp = "65",
            spoolId = spoolId,
        )

    fun openSpoolMimeRecords(payload: OpenSpoolPayload): List<NdefRecordView> = listOf(
        NdefRecordView(
            tnf = NdefRecordView.TNF_MIME_MEDIA,
            type = NfcRepository.MIME_OPENSPOOL.toByteArray(Charsets.US_ASCII),
            payload = OpenSpoolPayloadCodec.toJson(payload).toByteArray(Charsets.UTF_8),
        ),
    )

    fun jsonMimeRecords(payload: OpenSpoolPayload): List<NdefRecordView> = listOf(
        NdefRecordView(
            tnf = NdefRecordView.TNF_MIME_MEDIA,
            type = NfcRepository.MIME_JSON.toByteArray(Charsets.US_ASCII),
            payload = OpenSpoolPayloadCodec.toJson(payload).toByteArray(Charsets.UTF_8),
        ),
    )

    fun textPlainRecords(text: String): List<NdefRecordView> = listOf(
        NdefRecordView(
            tnf = NdefRecordView.TNF_MIME_MEDIA,
            type = "text/plain".toByteArray(Charsets.US_ASCII),
            payload = text.toByteArray(Charsets.UTF_8),
        ),
    )

    fun malformedOpenSpoolRecords(json: String): List<NdefRecordView> = listOf(
        NdefRecordView(
            tnf = NdefRecordView.TNF_MIME_MEDIA,
            type = NfcRepository.MIME_OPENSPOOL.toByteArray(Charsets.US_ASCII),
            payload = json.toByteArray(Charsets.UTF_8),
        ),
    )

    fun emptyOpenSpoolRecords(): List<NdefRecordView> = listOf(
        NdefRecordView(
            tnf = NdefRecordView.TNF_MIME_MEDIA,
            type = NfcRepository.MIME_OPENSPOOL.toByteArray(Charsets.US_ASCII),
            payload = ByteArray(0),
        ),
    )

    /** Uppercase to match `CardUid.fromBytes` output (NfcAdapterWrapper uses
     *  `"%02X".format`, so all production-derived UIDs are uppercase). */
    fun sampleUid(): CardUid = CardUid("04A1B2C3D4E580")

    @OptIn(ExperimentalCoroutinesApi::class)
    fun newRepository(
        wrapper: FakeNfcAdapterWrapper = FakeNfcAdapterWrapper(),
        clock: MutableClock = MutableClock(0L),
        ttlMs: Long = NfcRepository.TTL_MS_DEFAULT,
        scope: CoroutineScope = TestScope(UnconfinedTestDispatcher()),
        settingsRepository: com.spoolpainter.app.data.local.SettingsRepository =
            com.spoolpainter.app.support.FakeSettingsRepository(),
    ): NfcRepository = NfcRepository(
        wrapper = wrapper,
        scope = scope,
        ioDispatcher = UnconfinedTestDispatcher(),
        clock = clock,
        settingsRepository = settingsRepository,
        readLog = null,
        ttlMs = ttlMs,
    )
}
