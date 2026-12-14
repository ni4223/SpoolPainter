package com.spoolpainter.app.domain.usecases

import com.spoolpainter.app.data.local.SettingsRepository
import com.spoolpainter.app.data.local.TagStore
import com.spoolpainter.app.data.remote.spoolman.NativeTagSupport
import com.spoolpainter.app.data.remote.spoolman.SpoolmanOutcome
import com.spoolpainter.app.data.remote.spoolman.SpoolmanRepository
import com.spoolpainter.app.data.remote.spoolman.map
import com.spoolpainter.app.domain.models.SpoolmanSpool
import com.spoolpainter.app.domain.models.other
import com.spoolpainter.app.domain.primitives.CardUid
import com.spoolpainter.app.domain.primitives.SpoolTagUids
import javax.inject.Inject

/**
 * U29 D7 / S12e: switching the one tag list the app uses. Before the setting
 * changes, every tag in the list being left is copied into the new one, so
 * Reads and pairing find the same spools after the switch. The printer's own
 * switch lets an existing native tag win, so a stale copy would send the
 * printer to the old spool.
 *
 * For each tag in the old list: add the link in the new list, or move a
 * different one there (off the other spool, onto this one). Never deletes a
 * link on its own, never changes the old list (the printer's own switch
 * clears it; clearing it here would leave a printer still on the old list
 * with no links). A tag on several spools in the old list is skipped and
 * listed. Archived spools included. Running it again changes nothing. The
 * setting only changes when every write worked. Switching to Card UIDs first
 * creates Spoolman's card_uids field, which isn't made while native tags are
 * in use.
 */
class SwitchTagStoreUseCase @Inject constructor(
    private val spoolman: SpoolmanRepository,
    private val settings: SettingsRepository,
) {

    /** Link [uid] to [spoolId] in the new store, taking it off [offSpoolIds]. */
    data class Change(val uid: CardUid, val spoolId: Int, val offSpoolIds: List<Int>)

    data class Skipped(val uid: CardUid, val spoolIds: List<Int>)

    data class Plan(
        val target: TagStore,
        val changes: List<Change>,
        val skipped: List<Skipped>,
    )

    sealed interface Result {
        val plan: Plan

        data class Switched(override val plan: Plan) : Result

        /** Some writes failed; the setting is unchanged. */
        data class Failed(override val plan: Plan, val done: Int, val failures: List<String>) : Result
    }

    /** Reads every spool fresh and works out the line-up for [target]. */
    suspend fun plan(target: TagStore): SpoolmanOutcome<Plan> {
        val support = spoolman.checkServerVersion()
        if (target == TagStore.Native && support !is NativeTagSupport.Supported) {
            return SpoolmanOutcome.ParseError(IllegalStateException("Spoolman native tags need Spoolman 0.27 or newer."))
        }
        return spoolman.fetchAllSpools().map { planFrom(it, target) }
    }

    suspend fun apply(plan: Plan): Result {
        if (plan.target == TagStore.CardUids) {
            failureOf(spoolman.ensureCardUidsField())?.let {
                return Result.Failed(plan, done = 0, failures = listOf("Card UIDs field: $it"))
            }
        }
        var done = 0
        val failures = mutableListOf<String>()
        for (change in plan.changes) {
            val failure = change.offSpoolIds.firstNotNullOfOrNull { off ->
                failureOf(spoolman.writeTagInStore(plan.target, off, change.uid, add = false))
                    ?.let { "#$off: $it" }
            } ?: failureOf(spoolman.writeTagInStore(plan.target, change.spoolId, change.uid, add = true))
                ?.let { "#${change.spoolId}: $it" }
            if (failure == null) done++ else failures += "${change.uid.hex} $failure"
        }
        if (plan.changes.isNotEmpty()) runCatching { spoolman.refresh() }
        if (failures.isNotEmpty()) return Result.Failed(plan, done, failures)
        settings.setTrustedTagStore(plan.target)
        return Result.Switched(plan)
    }

    private fun failureOf(outcome: SpoolmanOutcome<*>): String? = when (outcome) {
        is SpoolmanOutcome.Success<*> -> null
        is SpoolmanOutcome.HttpError -> outcome.message.ifBlank { "HTTP ${outcome.code}" }
        is SpoolmanOutcome.NetworkError -> outcome.cause.message ?: "network error"
        is SpoolmanOutcome.ParseError -> outcome.cause.message ?: "unexpected reply"
    }

    companion object {
        fun planFrom(spools: List<SpoolmanSpool>, target: TagStore): Plan {
            val source = target.other()
            val inSource = holders(spools, source)
            val inTarget = holders(spools, target)
            val changes = mutableListOf<Change>()
            val skipped = mutableListOf<Skipped>()
            for ((uid, ids) in inSource) {
                if (ids.size > 1) {
                    skipped += Skipped(uid, ids)
                    continue
                }
                val spoolId = ids.single()
                val already = inTarget[uid].orEmpty()
                if (already == listOf(spoolId)) continue
                changes += Change(uid, spoolId, already.filter { it != spoolId })
            }
            return Plan(target, changes, skipped)
        }

        private fun holders(spools: List<SpoolmanSpool>, store: TagStore): Map<CardUid, List<Int>> {
            val map = LinkedHashMap<CardUid, MutableList<Int>>()
            for (spool in spools) {
                val id = spool.id ?: continue
                for (uid in SpoolTagUids.inStore(store, spool).distinct()) {
                    val list = map.getOrPut(uid) { mutableListOf() }
                    if (id !in list) list += id
                }
            }
            return map
        }
    }
}
