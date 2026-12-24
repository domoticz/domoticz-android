package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.ActionStatus
import nl.hnogames.domoticz.triggers.routine.ClaimState
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineNotes
import nl.hnogames.domoticz.triggers.routine.RoutineReason
import nl.hnogames.domoticz.triggers.routine.RoutineProblem
import nl.hnogames.domoticz.triggers.routine.RoutineRunRecord
import nl.hnogames.domoticz.triggers.routine.RoutineSource
import nl.hnogames.domoticz.triggers.routine.RunState

/** What the hub knows about the stored routines. */
class RoutineHubInput(
    val list: RoutineList,
    val claim: (TriggerKind, String) -> ClaimState,
    val lastRun: (String) -> RoutineRunRecord?,
    val serverMissing: (Routine) -> Boolean,
)

/** Why the own action of a trigger does not run. */
sealed class UsedBy {
    /** [names] of the routines that name the trigger; a name may be empty. */
    data class Routines(val names: List<String>) : UsedBy()

    /** Held by a claim although no stored routine names it. */
    object Held : UsedBy()

    /** It cannot be told whether a routine took the trigger over. */
    object Unknown : UsedBy()
}

/** One trigger of a routine; [name] is null when no stored trigger has its source. */
data class RoutineTriggerLine(val kind: TriggerKind, val name: String?, val events: List<TriggerEvent>)

/** A state of a routine card, each shown as a sentence. */
enum class RoutineNote { DAMAGED, NEEDS_NEWER, MISSING_TRIGGER, MISSING_SERVER, MASTER_OFF, MASTER_KINDS_OFF, TRIGGER_OFF, OFF }

enum class RoutineRunText { RUNNING, DONE, FAILED, NO_MATCH, UNREADABLE, INTERRUPTED }

data class RoutineRun(val text: RoutineRunText, val age: TriggerRowUi.Age, val amount: Int)

/** What the repair banner is about; null state: nothing to repair. */
sealed class RoutineRepair {
    object Newer : RoutineRepair()
    object Damaged : RoutineRepair()
    object Unknown : RoutineRepair()
    data class Kept(val claims: List<RoutineSource>) : RoutineRepair()

    companion object {
        fun of(list: RoutineList, newer: Boolean, cannotTell: Boolean, kept: List<RoutineSource>): RoutineRepair? {
            // a claim of a kind this version does not know cannot be released here
            val known = kept.filter { claim -> TriggerKind.values().any { it.name == claim.kind } }
            return when {
                newer -> Newer
                list is RoutineList.Unreadable -> Damaged
                cannotTell -> Unknown
                known.isNotEmpty() -> Kept(known)
                else -> null
            }
        }
    }
}

/** A kept claim as the payload of the repair list, so a pick means that claim whatever is stored by then. */
object ClaimPayload {
    fun of(claim: RoutineSource): String = "${claim.kind}\n${claim.source}"

    fun find(payload: String, kept: List<RoutineSource>): RoutineSource? = kept.firstOrNull { of(it) == payload }
}

/** Pure building of the routine section of the hub. */
object RoutineHubSection {
    private fun entries(list: RoutineList) = (list as? RoutineList.Ok)?.entries.orEmpty()

    private fun name(entry: RoutineEntry) = when (entry) {
        is RoutineEntry.Ready -> entry.routine.name
        is RoutineEntry.Blocked -> entry.name.orEmpty()
    }

    /** The names of the routines that use the source. */
    fun using(list: RoutineList, kind: TriggerKind, source: String): List<String> {
        val wanted = RoutineSource(kind.name, source)
        return entries(list).filter { wanted in it.sources }.map { name(it) }
    }

    /** How many sources of [kind] the routines name. */
    fun sources(list: RoutineList, kind: TriggerKind): Int =
        entries(list).flatMap { it.sources }.filter { it.kind == kind.name }.distinct().size

    fun usedBy(input: RoutineHubInput, kind: TriggerKind, source: String?): UsedBy? {
        if (source.isNullOrEmpty()) return null
        return when (input.claim(kind, source)) {
            ClaimState.FREE -> null
            ClaimState.UNKNOWN -> UsedBy.Unknown
            ClaimState.CLAIMED -> using(input.list, kind, source).let { if (it.isEmpty()) UsedBy.Held else UsedBy.Routines(it) }
        }
    }

    fun run(record: RoutineRunRecord?, now: Long): RoutineRun? {
        if (record == null) return null
        val (age, amount) = TriggerRowUi.age(record.eventTime, now)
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
        filter: TriggerKind?,
        input: RoutineHubInput,
        rows: Map<TriggerKind, List<TriggerRow>>,
        masterOn: (TriggerKind) -> Boolean,
        serverCount: Int,
        now: Long,
    ): List<HubItem> {
        val ready = entries(input.list).filterIsInstance<RoutineEntry.Ready>().map { it.routine }
        val cards = entries(input.list).mapIndexedNotNull { index, entry ->
            if (filter != null && entry.sources.none { it.kind == filter.name }) null
            else card(index, entry, ready, input, rows, masterOn, serverCount, now)
        }
        // a list that cannot be read is told by the repair banner, not as "none yet"
        val none = filter == null && cards.isEmpty() && input.list !is RoutineList.Unreadable
        // the editor can make the first trigger, so a routine can always be started
        return when {
            cards.isNotEmpty() -> listOf(HubItem.RoutineHeader(cards.size, true)) + cards
            // the button is under the text that says there are none
            none -> listOf(HubItem.RoutineHeader(0), HubItem.NoRoutines(true))
            else -> emptyList()
        }
    }

    private fun card(
        index: Int, entry: RoutineEntry, ready: List<Routine>, input: RoutineHubInput, rows: Map<TriggerKind, List<TriggerRow>>,
        masterOn: (TriggerKind) -> Boolean, serverCount: Int, now: Long,
    ): HubItem.RoutineCard {
        if (entry !is RoutineEntry.Ready) {
            val blocked = entry as RoutineEntry.Blocked
            val note = if (blocked.problem == RoutineProblem.NEEDS_NEWER_VERSION) RoutineNote.NEEDS_NEWER else RoutineNote.DAMAGED
            return HubItem.RoutineCard(index, entry, emptyList(), listOf(note), null, null)
        }
        val routine = entry.routine
        val matched = ArrayList<TriggerRow>()
        var missing = false
        var starterOff = false
        val triggers = routine.triggers.groupBy { it.kind to it.source }.map { (key, list) ->
            val (kind, source) = key
            val events = list.map { it.event }
            // a starter of the routine's own says itself what it is called and whether it is on
            val own = list.firstOrNull { it.name != null || it.data != null }
            if (own != null) {
                val lost = RoutineNotes.isLost(source, own.data)
                if (lost) missing = true
                if (list.any { !it.enabled }) starterOff = true
                return@map RoutineTriggerLine(kind, own.name.orEmpty().takeUnless { lost }, events)
            }
            val found = rows[kind].orEmpty().filter { it.draft.runId == source }
            matched.addAll(found)
            if (found.isEmpty()) missing = true
            RoutineTriggerLine(kind, found.firstOrNull()?.draft?.name, events)
        }
        val notes = ArrayList<RoutineNote>()
        if (missing) notes.add(RoutineNote.MISSING_TRIGGER)
        if (input.serverMissing(routine)) notes.add(RoutineNote.MISSING_SERVER)
        val kinds = routine.triggers.map { it.kind }.distinct()
        val offKinds = kinds.filterNot(masterOn)
        // with several kinds the others still start it, so name the ones that are off
        if (offKinds.isNotEmpty()) notes.add(if (kinds.size > 1) RoutineNote.MASTER_KINDS_OFF else RoutineNote.MASTER_OFF)
        if (starterOff || matched.any { !it.draft.enabled }) notes.add(RoutineNote.TRIGGER_OFF)
        if (!routine.enabled) notes.add(RoutineNote.OFF)
        return HubItem.RoutineCard(
            index, entry, triggers, notes, run(input.lastRun(routine.id), now),
            TriggerRowUi.serverLabel(routine.serverName, serverCount), offKinds,
            RoutineReason.of(routine, ready),
        )
    }
}
