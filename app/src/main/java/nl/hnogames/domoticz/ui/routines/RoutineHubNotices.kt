package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.Routine
import nl.hnogames.domoticz.routines.engine.StoredRepair
import nl.hnogames.domoticz.routines.engine.UpgradeResult
import nl.hnogames.domoticz.routines.engine.UpgradeWait

internal enum class StatusAction { NONE, SERVER_SETTINGS, RETRY, REMOVE_DAMAGED }

/** What the hub tells above the list once routines took the place of the trigger lists. */
internal sealed class RoutineNotice {
    /** The lists are not converted yet. */
    data class Waiting(val reason: UpgradeWait) : RoutineNotice()

    /** Converting failed; nothing changed. */
    object Failed : RoutineNotice()

    /** Converting keeps failing: the old triggers can be discarded. */
    object Discard : RoutineNotice()

    /** Actions wait to be allowed; [first] is the routine to start with. */
    data class Unconfirmed(val count: Int, val first: String) : RoutineNotice()

    data class Repair(val item: StoredRepair) : RoutineNotice()

    companion object {
        fun of(
            routines: List<Routine>, repairs: List<StoredRepair>, upgrade: UpgradeResult?, canDiscard: Boolean = false,
        ): List<RoutineNotice> {
            val out = ArrayList<RoutineNotice>()
            if (upgrade is UpgradeResult.Waiting) out.add(Waiting(upgrade.reason))
            if (upgrade == UpgradeResult.Failed) out.add(Failed)
            if (upgrade == UpgradeResult.Failed && canDiscard) out.add(Discard)
            val waiting = routines.filter { r -> r.actions.any { it.unconfirmed } }
            if (waiting.isNotEmpty()) out.add(Unconfirmed(waiting.size, waiting.first().id))
            repairs.forEach { out.add(Repair(it)) }
            return out
        }

        /** What the button of the status screen does for [notice]; [damaged]: the stored routines cannot be read. */
        fun statusAction(notice: RoutineNotice?, damaged: Boolean): StatusAction = when (notice) {
            is Waiting -> when (notice.reason) {
                UpgradeWait.NO_SERVER, UpgradeWait.SERVERS_UNREADABLE -> StatusAction.SERVER_SETTINGS
                UpgradeWait.ROUTINES_UNREADABLE -> if (damaged) StatusAction.REMOVE_DAMAGED else StatusAction.RETRY
                UpgradeWait.NEWER -> StatusAction.NONE
            }
            Failed -> StatusAction.RETRY
            else -> StatusAction.NONE
        }

        /** Whether a routine that is on has a starter of [kind] that is on. */
        fun starts(routines: List<Routine>, kind: StarterKind): Boolean =
            routines.any { r -> r.enabled && r.starters.any { it.enabled && it.kind == kind } }
    }
}
