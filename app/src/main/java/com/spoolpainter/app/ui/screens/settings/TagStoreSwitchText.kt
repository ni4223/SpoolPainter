package com.spoolpainter.app.ui.screens.settings

import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.remote.spoolman.NativeTagSupport
import com.spoolpainter.app.domain.models.label
import com.spoolpainter.app.domain.models.other
import com.spoolpainter.app.domain.usecases.SwitchTagStoreUseCase

/** U29: words for the "Spoolman tag storage" setting and its switch
 *  (plan S12b; title and help line renamed 2026-12-14). */
object TagStoreSwitchText {

    const val TITLE = "Spoolman tag storage"

    const val HELP = "Where Spoolman saves your tag UIDs. Pick the same as your printer."

    /** U29 S10, option B: shown instead of the choice when Spoolman is older
     *  than 0.27 or didn't answer. No version (maintainer, 2026-12-14: "drop"). */
    const val INFO_LINE =
        "SpoolPainter now supports Spoolman native tags. Update Spoolman to 0.27 or newer to try it."

    /** Version check failed or still running (often: Spoolman offline). */
    const val VERSION_UNKNOWN = "Couldn't check your Spoolman version yet."

    /** The line under the options. [urlSet]: a Spoolman URL is saved. On a
     *  server not known to be 0.27+ the options show only while native tags
     *  is picked or a switch is under way ([tagStoreCardMode]). */
    fun caption(support: NativeTagSupport, trusted: TagStore, urlSet: Boolean): String = when (support) {
        is NativeTagSupport.Supported -> HELP
        // Native picked on an old server: Reads and Writes fail until the
        // user picks Card UIDs (no fallback since U29 S12e).
        is NativeTagSupport.Unsupported -> listOfNotNull(
            NEEDS_0_27,
            support.version?.let { "You're on $it." },
            "Select ${TagStore.CardUids.label}.".takeIf { trusted == TagStore.Native },
        ).joinToString(" ")
        NativeTagSupport.Unknown -> if (urlSet) VERSION_UNKNOWN else NEEDS_0_27
    }

    /** The printer's own option names (firmware-config → Spoolman Tag
     *  Storage), so the two are easy to match. */
    fun optionLabel(store: TagStore): String = store.label

    fun confirmTitle(target: TagStore): String = "Switch to ${target.label}?"

    fun confirmBody(plan: SwitchTagStoreUseCase.Plan): String {
        val target = plan.target.label
        val source = plan.target.other().label
        val n = plan.changes.size
        val lines = mutableListOf(
            if (n == 0) {
                "Nothing to change: $target already match $source."
            } else {
                "${tags(n)} will be added or moved in $target to match $source."
            },
        )
        if (plan.skipped.isNotEmpty()) {
            lines += "${tags(plan.skipped.size)} on more than one spool will be skipped (listed after)."
        }
        // 2.5.0 (maintainer: "Ship, with a warning"): released U1 firmware
        // has no native tags setting yet (hidden on develop).
        if (plan.target == TagStore.Native) lines += NATIVE_PRINTER_WARNING
        lines += "Switch the app first, then the printer (firmware-config → Spoolman Tag Storage)."
        return lines.joinToString("\n\n")
    }

    fun doneTitle(result: SwitchTagStoreUseCase.Result): String = when (result) {
        is SwitchTagStoreUseCase.Result.Switched -> "Now using ${result.plan.target.label}"
        is SwitchTagStoreUseCase.Result.Failed -> "Not switched"
    }

    fun doneBody(result: SwitchTagStoreUseCase.Result): String {
        val plan = result.plan
        val lines = mutableListOf<String>()
        when (result) {
            is SwitchTagStoreUseCase.Result.Switched -> {
                lines += "${tags(plan.changes.size)} lined up."
                lines += "Now switch the printer: firmware-config → Spoolman Tag Storage → ${plan.target.label}."
            }
            is SwitchTagStoreUseCase.Result.Failed -> {
                lines += "Couldn't line up ${tags(result.failures.size)}, so the app still uses " +
                    "${plan.target.other().label}. Run the switch again to retry " +
                    "(${result.done} done, they won't be redone)."
                lines += result.failures.take(MAX_LISTED).joinToString("\n") { "• $it" } +
                    more(result.failures.size)
            }
        }
        if (plan.skipped.isNotEmpty()) {
            lines += "Skipped, on more than one spool (fix in Spoolman):\n" +
                plan.skipped.take(MAX_LISTED).joinToString("\n") { s ->
                    "• ${s.uid.hex} on ${s.spoolIds.joinToString(", ") { "#$it" }}"
                } + more(plan.skipped.size)
        }
        return lines.joinToString("\n\n")
    }


    private fun tags(n: Int): String = if (n == 1) "1 tag" else "$n tags"

    private fun more(total: Int): String =
        if (total > MAX_LISTED) "\n…and ${total - MAX_LISTED} more" else ""

    private const val MAX_LISTED = 10

    private const val NEEDS_0_27 = "Spoolman native tags need Spoolman 0.27 or newer."

    const val NATIVE_PRINTER_WARNING =
        "Only switch if your printer uses Spoolman native tags too. Otherwise it won't find tags you pair from now on."
}
