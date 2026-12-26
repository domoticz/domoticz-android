package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.ActionStatus
import nl.hnogames.domoticz.routines.engine.Routine
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineList
import nl.hnogames.domoticz.routines.engine.RoutineNotes
import nl.hnogames.domoticz.routines.engine.RoutineReason
import nl.hnogames.domoticz.routines.engine.RoutineProblem
import nl.hnogames.domoticz.routines.engine.RoutineRunRecord
import nl.hnogames.domoticz.routines.engine.RoutineSource
import nl.hnogames.domoticz.routines.engine.RunState

/** What the hub knows about the stored routines. */
class RoutineHubInput(
    val list: RoutineList,
    val lastRun: (String) -> RoutineRunRecord?,
    val serverMissing: (Routine) -> Boolean,
)

/** One starter of a routine; [name] is null when the routine has no starter for its source. */
data class RoutineStarterLine(val kind: StarterKind, val name: String?, val events: List<StarterEvent>)

/** A state of a routine card, each shown as a sentence. */
enum class RoutineNote { DAMAGED, NEEDS_NEWER, MISSING_STARTER, MISSING_SERVER, MASTER_OFF, MASTER_KINDS_OFF, STARTER_OFF, OFF }

enum class RoutineRunText { RUNNING, DONE, FAILED, NO_MATCH, UNREADABLE, INTERRUPTED }

data class RoutineRun(val text: RoutineRunText, val age: StarterRowUi.Age, val amount: Int)

/** What the repair banner is about; null state: nothing to repair. */
sealed class RoutineRepair {
    object Newer : RoutineRepair()
    object Damaged : RoutineRepair()

    companion object {
        fun of(list: RoutineList, newer: Boolean): RoutineRepair? = when {
            newer -> Newer
            list is RoutineList.Unreadable -> Damaged
            else -> null
        }
    }
}

/** What can be done on the hub. While routines are paused only switching off and removing, next to looking. */
enum class HubAction {
    SWITCH_OFF, DELETE, ADD, EDIT, ENABLE, REVIEW;

    fun allowed(paused: Boolean): Boolean = !paused || this == SWITCH_OFF || this == DELETE
}

/** Pure building of the routine section of the hub. */
object RoutineHubSection {
    private fun entries(list: RoutineList) = (list as? RoutineList.Ok)?.entries.orEmpty()

    private fun name(entry: RoutineEntry) = when (entry) {
        is RoutineEntry.Ready -> entry.routine.name
        is RoutineEntry.Blocked -> entry.name.orEmpty()
    }

    /** The names of the routines that use the source. */
    fun using(list: RoutineList, kind: StarterKind, source: String): List<String> {
        val wanted = RoutineSource(kind.name, source)
        return entries(list).filter { wanted in it.sources }.map { name(it) }
    }

    /** How many sources of [kind] the routines name. */
    fun sources(list: RoutineList, kind: StarterKind): Int =
        entries(list).flatMap { it.sources }.filter { it.kind == kind.name }.distinct().size

    fun run(record: RoutineRunRecord?, now: Long): RoutineRun? {
        if (record == null) return null
        val (age, amount) = StarterRowUi.age(record.eventTime, now)
        val text = when (record.state) {
            RunState.RUNNING -> RoutineRunText.RUNNING
            RunState.CHECKS_NOT_MATCHED -> RoutineRunText.NO_MATCH
            RunState.CHECKS_UNREADABLE -> RoutineRunText.UNREADABLE
            RunState.INTERRUPTED -> RoutineRunText.INTERRUPTED
            RunState.DONE ->
                if (record.actions.all { it.status == ActionStatus.SENT || it.status == ActionStatus.ALREADY }) RoutineRunText.DONE
                else RoutineRunText.FAILED
        }
        return RoutineRun(text, age, amount)
    }

    /**
     * The routine part of the hub list. Without a filter there is always a header, with [HubItem.NoRoutines] when none is
     * stored; with a filter only the routines that use that kind, and nothing when there are none.
     */
    fun build(
        filter: StarterKind?,
        input: RoutineHubInput,
        masterOn: (StarterKind) -> Boolean,
        serverCount: Int,
        now: Long,
    ): List<HubItem> {
        val ready = entries(input.list).filterIsInstance<RoutineEntry.Ready>().map { it.routine }
        val cards = entries(input.list).mapIndexedNotNull { index, entry ->
            if (filter != null && entry.sources.none { it.kind == filter.name }) null
            else card(index, entry, ready, input, masterOn, serverCount, now)
        }
        // a list that cannot be read is told by the repair banner, not as "none yet"
        val none = cards.isEmpty() && input.list !is RoutineList.Unreadable
        // the editor can make the first starter, so a routine can always be started
        return when {
            cards.isNotEmpty() -> listOf(HubItem.RoutineHeader(cards.size, true)) + cards
            // the button is under the text that says there are none
            none -> listOf(
                HubItem.RoutineHeader(0),
                HubItem.NoRoutines(true, filter?.let { HubEmpty.Filtered(it) } ?: HubEmpty.All),
            )
            else -> emptyList()
        }
    }

    private fun card(
        index: Int, entry: RoutineEntry, ready: List<Routine>, input: RoutineHubInput,
        masterOn: (StarterKind) -> Boolean, serverCount: Int, now: Long,
    ): HubItem.RoutineCard {
        if (entry !is RoutineEntry.Ready) {
            val blocked = entry as RoutineEntry.Blocked
            val note = if (blocked.problem == RoutineProblem.NEEDS_NEWER_VERSION) RoutineNote.NEEDS_NEWER else RoutineNote.DAMAGED
            return HubItem.RoutineCard(index, entry, emptyList(), listOf(note), null, null)
        }
        val routine = entry.routine
        var missing = false
        var starterOff = false
        val starters = routine.starters.groupBy { it.kind to it.source }.map { (key, list) ->
            val (kind, source) = key
            val events = list.map { it.event }
            // a starter of the routine's own says itself what it is called and whether it is on
            val own = list.firstOrNull { it.name != null || it.data != null }
            if (own != null) {
                val lost = RoutineNotes.isLost(source, own.data)
                if (lost) missing = true
                if (list.any { !it.enabled }) starterOff = true
                return@map RoutineStarterLine(kind, own.name.orEmpty().takeUnless { lost }, events)
            }
            // only a starter of the routine's own can fire it
            missing = true
            RoutineStarterLine(kind, null, events)
        }
        val notes = ArrayList<RoutineNote>()
        if (missing) notes.add(RoutineNote.MISSING_STARTER)
        if (input.serverMissing(routine)) notes.add(RoutineNote.MISSING_SERVER)
        val kinds = routine.starters.map { it.kind }.distinct()
        val offKinds = kinds.filterNot(masterOn)
        // with several kinds the others still start it, so name the ones that are off
        if (offKinds.isNotEmpty()) notes.add(if (kinds.size > 1) RoutineNote.MASTER_KINDS_OFF else RoutineNote.MASTER_OFF)
        if (starterOff) notes.add(RoutineNote.STARTER_OFF)
        if (!routine.enabled) notes.add(RoutineNote.OFF)
        return HubItem.RoutineCard(
            index, entry, starters, notes, run(input.lastRun(routine.id), now),
            StarterRowUi.serverLabel(routine.serverName, serverCount), offKinds,
            RoutineReason.of(routine, ready),
        )
    }
}
