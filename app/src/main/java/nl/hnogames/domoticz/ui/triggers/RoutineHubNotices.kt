package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.StoredRepair
import nl.hnogames.domoticz.triggers.routine.UpgradeResult
import nl.hnogames.domoticz.triggers.routine.UpgradeWait

/** What the hub tells above the list once routines took the place of the trigger lists. */
internal sealed class RoutineNotice {
    /** The lists are not converted yet. */
    data class Waiting(val reason: UpgradeWait) : RoutineNotice()

    /** Converting failed; nothing changed. */
    object Failed : RoutineNotice()

    /** Actions wait to be allowed; [first] is the routine to start with. */
    data class Unconfirmed(val count: Int, val first: String) : RoutineNotice()

    data class Repair(val item: StoredRepair) : RoutineNotice()

    companion object {
        fun of(routines: List<Routine>, repairs: List<StoredRepair>, upgrade: UpgradeResult?): List<RoutineNotice> {
            val out = ArrayList<RoutineNotice>()
            if (upgrade is UpgradeResult.Waiting) out.add(Waiting(upgrade.reason))
            if (upgrade == UpgradeResult.Failed) out.add(Failed)
            val waiting = routines.filter { r -> r.actions.any { it.unconfirmed } }
            if (waiting.isNotEmpty()) out.add(Unconfirmed(waiting.size, waiting.first().id))
            repairs.forEach { out.add(Repair(it)) }
            return out
        }

        /** Whether a routine that is on has a starter of [kind] that is on. */
        fun starts(routines: List<Routine>, kind: TriggerKind): Boolean =
            routines.any { r -> r.enabled && r.triggers.any { it.enabled && it.kind == kind } }
    }
}
