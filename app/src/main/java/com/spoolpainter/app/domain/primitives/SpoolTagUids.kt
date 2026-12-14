package com.spoolpainter.app.domain.primitives

import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.domain.models.SpoolmanSpool

/** The tag UIDs a spool holds, per Spoolman tag list (U29). */
object SpoolTagUids {

    private val SEPARATORS = Regex("[\\s:_.\\-]")

    fun cardUids(spool: SpoolmanSpool): List<CardUid> =
        ExtraCardUidsCodec.decode(spool.extra?.get("card_uids") ?: "")

    fun native(spool: SpoolmanSpool): List<CardUid> =
        spool.tags.orEmpty().mapNotNull { normalise(it.uid) }

    fun inStore(store: TagStore, spool: SpoolmanSpool): List<CardUid> = when (store) {
        TagStore.CardUids -> cardUids(spool)
        TagStore.Native -> native(spool)
    }

    /** Spoolman's own UID normalisation: separators and a 0x prefix dropped,
     *  uppercase. Null when what's left isn't hex. */
    fun normalise(raw: String?): CardUid? {
        val cleaned = raw?.replace(SEPARATORS, "")?.uppercase()?.removePrefix("0X")
            ?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { CardUid(CardUid.normaliseHex(cleaned)) }.getOrNull()
    }
}
