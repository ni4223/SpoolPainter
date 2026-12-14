package com.spoolpainter.app.hardware.nfc

import android.nfc.Tag
import androidx.activity.ComponentActivity
import com.spoolpainter.app.domain.primitives.CardUid
import kotlinx.coroutines.Dispatchers

internal open class FakeNfcAdapterWrapper : NfcAdapterWrapper(adapter = null, dispatcher = Dispatchers.Unconfined) {

    var available: Boolean = true
    var attachedActivity: ComponentActivity? = null
    var attachCount: Int = 0
    var detachCount: Int = 0

    private var nextRead: () -> RawTagRead = { defaultRead }
    private var nextWriteThrowable: Throwable? = null
    private var nextReadback: () -> List<NdefRecordView>? = { lastWrittenRecords }

    var lastWrittenRecords: List<NdefRecordView>? = null
        private set
    var writeCallCount: Int = 0
        private set

    private val defaultRead: RawTagRead =
        RawTagRead(uid = CardUid("00"), records = null, techList = TechLists.NTAG_VIRGIN)

    override fun isAvailable(): Boolean = available

    var hardware: Boolean = true
    override fun hasHardware(): Boolean = hardware

    override fun enableForegroundDispatch(activity: ComponentActivity) {
        attachedActivity = activity
        attachCount++
    }

    override fun disableForegroundDispatch(activity: ComponentActivity) {
        if (attachedActivity === activity) {
            attachedActivity = null
        }
        detachCount++
    }

    override suspend fun read(tag: Tag): RawTagRead = nextRead()

    override suspend fun writeRecords(tag: Tag, records: List<NdefRecordView>) {
        writeCallCount++
        nextWriteThrowable?.let {
            nextWriteThrowable = null
            throw it
        }
        lastWrittenRecords = records
    }

    override suspend fun readRecords(tag: Tag): List<NdefRecordView>? = nextReadback()

    fun simulateRead(uid: CardUid, records: List<NdefRecordView>?) {
        // Tests use this for both blank and OpenSpool tags. Realistic NXP
        // NTAG shapes (U35): no records = never-formatted NTAG, records =
        // formatted NTAG.
        val techList = if (records == null) TechLists.NTAG_VIRGIN else TechLists.NTAG_FORMATTED
        nextRead = { RawTagRead(uid, records, techList) }
    }

    fun simulateRead(uid: CardUid, records: List<NdefRecordView>?, techList: List<String>) {
        // Vendor-classification tests need to drive techList directly so the
        // classifier sees MifareClassic / no-Ndef / etc. without going through
        // the simulateRead default.
        nextRead = { RawTagRead(uid, records, techList) }
    }

    fun simulateReadThrow(throwable: Throwable) {
        nextRead = { throw throwable }
    }

    fun simulateWriteFailure(throwable: Throwable) {
        nextWriteThrowable = throwable
    }

    fun simulateReadbackThrow(throwable: Throwable) {
        nextReadback = { throw throwable }
    }

    fun simulateReadback(records: List<NdefRecordView>?) {
        nextReadback = { records }
    }

    fun simulateReadbackEchoesWritten() {
        nextReadback = { lastWrittenRecords }
    }
}
