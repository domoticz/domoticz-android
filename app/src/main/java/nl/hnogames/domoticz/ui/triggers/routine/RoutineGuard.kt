package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction

data class GuardStarter(val kind: TriggerKind, val name: String, val event: TriggerEvent)

/** What a confirmation for a lock or protected device shows: the commands, and everything that then sends them. */
data class GuardSummary(val actions: List<RoutineAction>, val starters: List<GuardStarter>) {
    companion object {
        fun of(routine: Routine, actions: List<RoutineAction>, name: (TriggerKind, String) -> String?) = GuardSummary(
            actions,
            routine.triggers.filter { it.enabled }
                .map { GuardStarter(it.kind, name(it.kind, it.source) ?: it.name.orEmpty(), it.event) },
        )
    }
}
