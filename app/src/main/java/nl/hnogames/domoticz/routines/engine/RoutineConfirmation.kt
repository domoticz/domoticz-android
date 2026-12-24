package nl.hnogames.domoticz.routines.engine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind

/**
 * What a confirmation for a lock, security panel or protected device was given for: one command on one target, for the
 * starters the routine then had. Anything that can reach it in another way needs a new confirmation. Pure, and it needs
 * no device read.
 */
internal object RoutineConfirmation {
    /** [data] is part of it: the same source with another alias or position is reached in another way. */
    data class Starter(val kind: StarterKind, val source: String, val event: StarterEvent, val data: JsonObject?) {
        override fun toString() = "Starter($kind, $event)"
    }

    fun starters(starters: List<RoutineStarter>): Set<Starter> =
        starters.filter { it.enabled }.map { Starter(it.kind, it.source, it.event, it.data) }.toSet()

    fun what(a: RoutineAction) = listOf(a.idx, a.isSceneOrGroup, a.command, a.value, a.color, a.levelName)

    /** Allowed by the user, or converted from an old trigger that did exactly this. */
    private fun carries(a: RoutineAction) =
        !a.unconfirmed && (a.allowGuarded || a.exact && a.command == RoutineCommand.FOLLOW_TRIGGER)

    /** The starters [action] was confirmed for in [stored]; null when it never was. */
    fun confirmed(stored: Routine?, action: RoutineAction): Set<Starter>? =
        stored?.takeIf { r -> r.actions.any { carries(it) && what(it) == what(action) } }?.let { starters(it.starters) }

    /** A check that is gone or changed lets the routine run at more times than what was allowed. */
    private fun noWider(stored: Routine, edited: Routine) =
        starters(stored.starters).containsAll(starters(edited.starters)) && edited.checks.containsAll(stored.checks) &&
            stored.activeServer == edited.activeServer && stored.serverId == edited.serverId &&
            stored.serverName == edited.serverName

    /** True when the confirmation of [action] still holds with what [edited] has. */
    fun covered(stored: Routine?, action: RoutineAction, edited: Routine): Boolean =
        stored != null && carries(action) && confirmed(stored, action) != null && noWider(stored, edited)

    /** True when [stored] has this command, and [edited] starts and is checked no wider than it. */
    fun unchanged(stored: Routine?, action: RoutineAction, edited: Routine): Boolean =
        stored != null && stored.actions.any { what(it) == what(action) } && noWider(stored, edited)

    /** True when [action], or what [stored] did to the same target, was let through the guard of locks. */
    fun wasAllowed(stored: Routine?, action: RoutineAction): Boolean =
        action.allowGuarded || action.exact || stored?.actions.orEmpty().any {
            (it.allowGuarded || it.exact) && it.idx == action.idx && it.isSceneOrGroup == action.isSceneOrGroup
        }
}
