package com.spoolpainter.app.data.remote.spoolman

/** Whether the connected Spoolman can hold native tags (0.27+), from this
 *  session's `GET /api/v1/info`. Only [Supported] allows a native call. */
sealed interface NativeTagSupport {
    data object Unknown : NativeTagSupport
    data class Unsupported(val version: String?) : NativeTagSupport
    data class Supported(val version: String) : NativeTagSupport
}
