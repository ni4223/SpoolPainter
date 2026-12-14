package com.spoolpainter.app.data.remote.spoolman

import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.domain.models.SpoolmanFilament
import com.spoolpainter.app.domain.models.SpoolmanInfo
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.ExtraCardUidsCodec

/** U29 test helpers: spools with card_uids and native tags on the fake server. */
fun FakeSpoolmanApi.seedSpool(
    id: Int,
    cardUids: List<String> = emptyList(),
    native: List<String> = emptyList(),
    archived: Boolean = false,
) {
    spoolExtraFields += "card_uids"
    spoolList += SpoolmanSpool(
        id = id,
        filament = SpoolmanFilament(id = id, material = "PLA"),
        archived = archived,
        extra = mapOf("card_uids" to ExtraCardUidsCodec.encode(cardUids.map(::CardUid))),
    )
    native.forEach { spoolTags[it] = id }
}

fun FakeSpoolmanApi.cardUidsOf(id: Int): List<String> =
    ExtraCardUidsCodec.decode(spoolList.first { it.id == id }.extra?.get("card_uids") ?: "").map { it.hex }

fun FakeSpoolmanApi.nativeOf(id: Int): List<String> = spoolTags.filterValues { it == id }.keys.sorted()

/** Points the harness at a server of [version] and picks [trusted]. */
suspend fun SpoolmanRepositoryHarness.useServer(version: String, trusted: TagStore = TagStore.CardUids) {
    fakeApi.info = SpoolmanInfo(version = version)
    repository.checkServerVersion()
    settingsRepository.setTrustedTagStore(trusted)
    fakeApi.callLog.clear()
}

val FakeSpoolmanApi.tagWrites: List<String>
    get() = callLog.filter { it.startsWith("patchSpool") || it.startsWith("linkTag") || it.startsWith("unlinkTag") }
