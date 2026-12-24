package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineMigration
import nl.hnogames.domoticz.triggers.routine.RoutineRefusal
import nl.hnogames.domoticz.triggers.routine.RoutineReview
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import nl.hnogames.domoticz.triggers.routine.RoutineYes
import nl.hnogames.domoticz.triggers.routine.StarterMatch

/** What reading the device of an action told. */
internal enum class ReviewRead { ORDINARY, GUARDED, UNREADABLE }

internal enum class ReviewGroup {
    /** May be selected and switched on with others. */
    ORDINARY,

    /**
     * Confirmed on its own: a lock or protected device, a code, or a note that asks for more than a look, such as a
     * starter another routine has or a note this version does not know.
     */
    SINGLE,

    /** The user had switched it off: confirmed on its own. */
    WAS_OFF,
    READING,

    /** A device or its server cannot be read. */
    UNREADABLE,

    /** A routine that is on has the same phrase. */
    PHRASE,
}

internal data class ReviewItem(
    val routine: Routine, val group: ReviewGroup,
    /** A device is known to be a lock or protected. */
    val guarded: Boolean,
    /** The [RoutineStore.baselineOf] what is shown. */
    val baseline: String,
    /** A protected device of it has no stored passcode, so nothing is sent to it. */
    val codeMissing: Boolean = false,
    /** The actions that were read as a lock or protected device. */
    val guardedActions: List<RoutineAction> = emptyList(),
)

/** The decisions of the review of routines that are not switched on yet. */
internal object RoutineReviewModel {
    fun read(result: RoutineActionRules.Result): ReviewRead {
        val reason = (result as? RoutineActionRules.Result.Refused)?.reason
        return when (reason) {
            RoutineRefusal.LOCK, RoutineRefusal.PROTECTED, RoutineRefusal.MEMBER_GUARDED -> ReviewRead.GUARDED
            RoutineRefusal.MISSING, RoutineRefusal.MEMBERS_UNREADABLE -> ReviewRead.UNREADABLE
            else -> ReviewRead.ORDINARY
        }
    }

    /** The routines of [all] that wait for a review; [read] gives null while the device is being read. */
    fun items(
        all: List<Routine>, read: (Routine, RoutineAction) -> ReviewRead?, hasCode: (Routine) -> Boolean,
        lacksCode: (Routine, RoutineAction) -> Boolean = { _, _ -> false }, normalize: (String?) -> String,
    ): List<ReviewItem> = all.filter { RoutineReview.awaits(it) }.map { routine ->
        val reads = routine.actions.map { read(routine, it) }
        val guarded = ReviewRead.GUARDED in reads
        val others = all.filter { it.id != routine.id && it.enabled }
        val group = when {
            !routine.enabled && StarterMatch.sharesPhrase(routine, others, normalize) -> ReviewGroup.PHRASE
            ReviewRead.UNREADABLE in reads -> ReviewGroup.UNREADABLE
            null in reads -> ReviewGroup.READING
            routine.note == RoutineMigration.NOTE_WAS_OFF || routine.note == RoutineMigration.NOTE_OFF_IN_USE ||
                routine.note == RoutineMigration.NOTE_OFF_UNKNOWN ->
                ReviewGroup.WAS_OFF
            guarded || routine.actions.any { it.allowGuarded } || hasCode(routine) ||
                routine.note != null && routine.note != RoutineMigration.NOTE_IMPORTED -> ReviewGroup.SINGLE
            else -> ReviewGroup.ORDINARY
        }
        val codeMissing = routine.actions.any { lacksCode(routine, it) }
        ReviewItem(
            routine, group, guarded, RoutineStore.baselineOf(routine), codeMissing,
            routine.actions.filterIndexed { i, _ -> reads[i] == ReviewRead.GUARDED },
        )
    }

    /** The starters that are on, one line each with all the events it starts on, as (kind, source) to events. */
    fun starters(routine: Routine): List<Pair<RoutineTrigger, List<TriggerEvent>>> =
        routine.triggers.filter { it.enabled }.groupBy { it.kind to it.source }.values
            .map { list -> (list.firstOrNull { it.name != null } ?: list.first()) to list.map { it.event }.distinct() }

    /** What "select all" chooses: ids with what was shown of them. */
    fun all(items: List<ReviewItem>): Map<String, String> =
        items.filter { it.group == ReviewGroup.ORDINARY }.associate { it.routine.id to it.baseline }

    /** The chosen items that may still be switched on together: unchanged since they were chosen, and ordinary. */
    fun selected(items: List<ReviewItem>, chosen: Map<String, String>): List<ReviewItem> =
        items.filter { it.group == ReviewGroup.ORDINARY && chosen[it.routine.id] == it.baseline }

    /** The item that may still be switched on by itself: unchanged since it was asked about. */
    fun single(items: List<ReviewItem>, id: String, shown: String): ReviewItem? = items.firstOrNull {
        it.routine.id == id && it.baseline == shown && (it.group == ReviewGroup.SINGLE || it.group == ReviewGroup.WAS_OFF)
    }

    /** Nothing that is listed here is allowed to do more than the guard lets through. */
    fun yes(selected: List<ReviewItem>): List<RoutineYes> = selected.map { RoutineYes(it.routine.id, it.baseline) }
}
