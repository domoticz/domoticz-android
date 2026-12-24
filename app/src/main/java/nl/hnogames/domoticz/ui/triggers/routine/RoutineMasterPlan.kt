package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine

/**
 * Pure: what a save does with master switches that are off. [turnOn] starts no other routine; [ask] would make [others]
 * routines that are on start again, so the user decides.
 */
internal data class RoutineMasterPlan(val turnOn: List<TriggerKind>, val ask: List<TriggerKind>, val others: Int) {
    companion object {
        fun of(off: List<TriggerKind>, others: List<Routine>): RoutineMasterPlan {
            fun waiting(kind: TriggerKind) =
                others.filter { r -> r.enabled && r.triggers.any { it.enabled && it.kind == kind } }.map { it.id }
            val (ask, turnOn) = off.partition { waiting(it).isNotEmpty() }
            return RoutineMasterPlan(turnOn, ask, ask.flatMap { waiting(it) }.distinct().size)
        }
    }
}
