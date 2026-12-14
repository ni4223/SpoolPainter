package com.spoolpainter.app.domain.primitives

/**
 * Version gate for Spoolman's native tags, which shipped in 0.27.0.
 *
 * Load-bearing: Spoolman older than 0.27 has no tag endpoints and ignores
 * `?tag=`, returning every spool, so nothing native may run against it.
 * A pre-release of 0.27.0 ("0.27.0-rc1") counts as 0.27.0. A null, blank or
 * unparsable version fails closed.
 */
object SpoolmanVersion {

    fun supportsNativeTags(version: String?): Boolean {
        val parts = parse(version) ?: return false
        val major = parts[0]
        val minor = parts.getOrNull(1) ?: 0
        return major > 0 || minor >= 27
    }

    /** "0.27.1" → [0, 27, 1]; "v0.27.0-rc1" → [0, 27, 0]. Stops at the first
     *  segment that isn't all digits; null when there's no leading number. */
    internal fun parse(version: String?): List<Int>? {
        val trimmed = version?.trim()?.removePrefix("v")?.removePrefix("V")
            ?.takeIf { it.isNotEmpty() } ?: return null
        val numbers = mutableListOf<Int>()
        for (segment in trimmed.split('.')) {
            val digits = segment.takeWhile { it.isDigit() }
            numbers += digits.toIntOrNull() ?: break
            if (digits.length < segment.length) break
        }
        return numbers.takeIf { it.isNotEmpty() }
    }
}
