package com.spoolpainter.app.domain.models

import com.spoolpainter.app.data.local.TagStore

fun TagStore.other(): TagStore = when (this) {
    TagStore.CardUids -> TagStore.Native
    TagStore.Native -> TagStore.CardUids
}

/** User-facing list name, the printer's own option names. */
val TagStore.label: String
    get() = when (this) {
        TagStore.CardUids -> "Card UIDs"
        TagStore.Native -> "Spoolman native tags"
    }
