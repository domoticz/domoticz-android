package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind

/**
 * What a confirmation for a lock, security panel or protected device was given for: one command on one target, for the
 * starters the routine then had. Anything that can reach it in another way needs a new confirmation. Pure, and it needs
 * no device read.
 */
internal object RoutineConfirmation {
    /** [data] is part of it: the same source with another alias or position is reached in another way. */
    data class Starter(val kind: TriggerKind, val source: String, val event: TriggerEvent, val data: JsonObject?) {
        override fun toString() = "Starter($kind, $event)"
    }

    fun starters(triggers: List<RoutineTrigger>): Set<Starter> =
        triggers.filter { it.enabled }.map { Starter(it.kind, it.source, it.event, it.data) }.toSet()

    private fun what(a: RoutineAction) = listOf(a.idx, a.isSceneOrGroup, a.command, a.value, a.color, a.levelName)

    /** Allowed by the user, or converted from a trigger that did exactly this. */
    private fun carries(a: RoutineAction) =
        !a.unconfirmed && (a.allowGuarded || a.exact && a.command == RoutineCommand.FOLLOW_TRIGGER)

    /** The starters [action] was confirmed for in [stored]; null when it never was. */
    fun confirmed(stored: Routine?, action: RoutineAction): Set<Starter>? =
        stored?.takeIf { r -> r.actions.any { carries(it) && what(it) == what(action) } }?.let { starters(it.triggers) }

    /** True when the confirmation of [action] still holds with [triggers]. */
    fun covered(stored: Routine?, action: RoutineAction, triggers: List<RoutineTrigger>): Boolean =
        carries(action) && confirmed(stored, action)?.containsAll(starters(triggers)) == true

    /** True when [stored] has this command and every starter of [triggers] already. */
    fun unchanged(stored: Routine?, action: RoutineAction, triggers: List<RoutineTrigger>): Boolean =
        stored != null && stored.actions.any { what(it) == what(action) } &&
            starters(stored.triggers).containsAll(starters(triggers))

    /** True when [action], or what [stored] did to the same target, was let through the guard of locks. */
    fun wasAllowed(stored: Routine?, action: RoutineAction): Boolean =
        action.allowGuarded || action.exact || stored?.actions.orEmpty().any {
            (it.allowGuarded || it.exact) && it.idx == action.idx && it.isSceneOrGroup == action.isSceneOrGroup
        }
}
