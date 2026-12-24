package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCheck

data class GuardStarter(val kind: TriggerKind, val name: String, val event: TriggerEvent)

/** What a confirmation for a lock or protected device shows: the commands, and everything that then sends them. */
data class GuardSummary(
    val actions: List<RoutineAction>, val starters: List<GuardStarter>,
    /** The names of the devices among [actions] that could not be read. */
    val unread: List<String> = emptyList(),
    val checks: List<RoutineCheck> = emptyList(), val activeServer: Boolean = false, val serverName: String? = null,
    /** The asking screen does not read devices, so it cannot call them locks or protected ones. */
    val unchecked: Boolean = false,
) {
    /** Only voice starts it, and voice never operates a lock or alarm panel: for one, the yes would do nothing. */
    val voiceOnly: Boolean get() = starters.isNotEmpty() && starters.all { it.kind == TriggerKind.SPEECH }

    /** None of the devices is known to be a lock or protected. */
    val allUnread: Boolean get() = actions.isNotEmpty() && unread.size == actions.size

    companion object {
        fun of(routine: Routine, actions: List<RoutineAction>, name: (TriggerKind, String) -> String?) = GuardSummary(
            actions,
            routine.triggers.filter { it.enabled }
                .map { GuardStarter(it.kind, name(it.kind, it.source) ?: it.name.orEmpty(), it.event) },
            checks = routine.checks, activeServer = routine.activeServer, serverName = routine.serverName,
        )
    }
}
