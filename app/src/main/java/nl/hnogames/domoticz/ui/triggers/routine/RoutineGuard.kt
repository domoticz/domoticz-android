package nl.hnogames.domoticz.ui.triggers.routine

import com.google.gson.Gson
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCheck

/** The yes to the question about a routine, as the payload of its dialog. */
data class GuardedYes(
    val id: String,
    /** The ids of the actions that were read as a lock or protected device; only those may be allowed to do more. */
    val guarded: Set<String>,
    /** The baseline of the routine as it was asked about. */
    val shown: String,
) {
    fun encode(): String = Gson().toJson(listOf(id, shown) + guarded)

    companion object {
        fun decode(payload: String): GuardedYes? = runCatching {
            val parts = Gson().fromJson(payload, Array<String>::class.java)
            GuardedYes(parts[0], parts.drop(2).toSet(), parts[1])
        }.getOrNull()
    }
}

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
