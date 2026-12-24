package nl.hnogames.domoticz.ui.routines.editor

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.Routine
import nl.hnogames.domoticz.routines.engine.RoutineAction
import nl.hnogames.domoticz.routines.engine.RoutineCheck
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineJson
import nl.hnogames.domoticz.routines.engine.RoutineSource
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.routines.engine.RoutineStarter
import nl.hnogames.domoticz.ui.routines.RoutineConversion
import java.util.UUID

/*
 * What the routine editor holds. A draft may be incomplete, see RoutineValidation. Each row has a [key] that stays the
 * same while it is edited, and keeps the stored fields this version does not know. No passcode is ever part of it.
 */

data class EventRow(val event: StarterEvent, val extra: JsonObject = JsonObject())

/** One source with the events that start the routine. [name] and [data] are set for a starter of the routine's own. */
data class SourceRow(
    val key: Int, val kind: StarterKind, val source: String, val events: List<EventRow>,
    val name: String? = null, val enabled: Boolean = true, val data: JsonObject? = null,
) {
    val routineSource get() = RoutineSource(kind.name, source)

    /** True when the starter does not stand for a stored old trigger of the lists. */
    val isOwn get() = name != null || data != null || !enabled
    override fun toString() = "SourceRow($kind)"
}

data class CheckRow(val key: Int, val check: RoutineCheck)

data class ActionRow(val key: Int, val action: RoutineAction)

/** The last removed row, to put back where it was. */
sealed class RemovedRow {
    abstract val index: Int

    data class Source(override val index: Int, val row: SourceRow) : RemovedRow()
    data class Check(override val index: Int, val row: CheckRow) : RemovedRow()
    data class Action(override val index: Int, val row: ActionRow) : RemovedRow()
}

data class RoutineDraft(
    /** The stored routine as it was opened, null for a new one. */
    val baseline: String?,
    val id: String,
    val name: String = "",
    val serverId: String? = null,
    val serverName: String? = null,
    val enabled: Boolean = true,
    val sources: List<SourceRow> = emptyList(),
    val checks: List<CheckRow> = emptyList(),
    val actions: List<ActionRow> = emptyList(),
    val extra: JsonObject = JsonObject(),
    val serverExtra: JsonObject = JsonObject(),
    val nextKey: Int = 1,
    val removed: RemovedRow? = null,
    val note: String? = null,
    /** The routine goes to whichever server is active; [serverId] and [serverName] are null then. */
    val activeServer: Boolean = false,
) {
    /** A new draft is dirty once something was put into it; the server alone does not count. */
    val isDirty: Boolean
        get() {
            val stored = baselineRoutine()
                ?: return name.isNotEmpty() || sources.isNotEmpty() || checks.isNotEmpty() || actions.isNotEmpty()
            // through a draft, so the order the rows are written in makes no difference
            return RoutineJson.toJson(toRoutine()) != RoutineJson.toJson(of(stored).toRoutine())
        }

    fun baselineRoutine(): Routine? =
        baseline?.let { (RoutineJson.readEntry(JsonParser.parseString(it)) as? RoutineEntry.Ready)?.routine }

    /** [savedName]: see [RoutineDefaults.name]. */
    fun toRoutine(savedName: String = name): Routine = Routine(
        savedName, serverId, serverName,
        sources.flatMap { s ->
            s.events.map { RoutineStarter(s.kind, s.source, it.event, it.extra, s.name, s.enabled, s.data) }
        },
        checks.map { it.check },
        actions.map { it.action },
        enabled, id, extra, serverExtra, note, activeServer,
    )

    override fun toString() = "RoutineDraft(sources=${sources.size}, checks=${checks.size}, actions=${actions.size})"

    companion object {
        fun new(serverId: String?, serverName: String?, id: String = UUID.randomUUID().toString()) =
            RoutineDraft(null, id, serverId = serverId, serverName = serverName)

        fun of(routine: Routine): RoutineDraft {
            var key = 1
            // by all a starter holds, so two that differ in more than the event stay two
            val sources = routine.starters.groupBy { listOf(it.kind, it.source, it.name, it.enabled, it.data) }.values
                .map { starters ->
                    val t = starters.first()
                    SourceRow(
                        key++, t.kind, t.source, starters.map { EventRow(it.event, it.extra) }, t.name, t.enabled, t.data,
                    )
                }
            val checks = routine.checks.map { CheckRow(key++, it) }
            val actions = routine.actions.map { ActionRow(key++, it) }
            return RoutineDraft(
                RoutineStore.baselineOf(routine), routine.id, routine.name, routine.serverId, routine.serverName,
                routine.enabled, sources, checks, actions, routine.extra, routine.serverExtra, key,
                note = routine.note, activeServer = routine.activeServer,
            )
        }
    }
}

/** What a new routine, starter, check or action starts with. */
object RoutineDefaults {
    fun events(kind: StarterKind): List<EventRow> = listOf(EventRow(RoutineConversion.events(kind).first()))

    fun window() = RoutineCheck.TimeWindow(22 * 60, 6 * 60)

    fun weekdays() = RoutineCheck.Weekdays((1..7).toSet())

    val COMMAND = RoutineCommand.ON

    /** What an action on a target that takes [offered] starts with. */
    fun command(offered: List<RoutineCommand>): RoutineCommand =
        if (COMMAND in offered) COMMAND else offered.firstOrNull() ?: COMMAND

    /** The name to save: an empty one becomes the name of the first starter. */
    fun name(draft: RoutineDraft, starterName: (SourceRow) -> String?): String =
        draft.name.trim().ifEmpty { draft.sources.firstOrNull()?.let(starterName).orEmpty() }
}
