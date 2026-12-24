package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutinePhrases
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.routine.AcceptedRun
import nl.hnogames.domoticz.triggers.routine.ActionStatus
import nl.hnogames.domoticz.triggers.routine.QueuedRun
import nl.hnogames.domoticz.triggers.routine.RoutineExecution
import nl.hnogames.domoticz.triggers.routine.RoutineRunRecord
import nl.hnogames.domoticz.triggers.routine.RunDirection
import nl.hnogames.domoticz.triggers.routine.RunState

/** Whether the sheet still waits, and how it marks what it shows. */
enum class RoutineTone { BUSY, DONE, PROBLEM }

/** What the sheet says about a routine that a saved phrase asked for. Pure; the texts take the routine's name. */
object RoutineVoice {
    /** How long the sheet waits for the outcome. */
    const val WAIT_MS = 10_000L
    const val POLL_MS = 500L

    enum class Status(val text: Int, val tone: RoutineTone) {
        STARTED(R.string.speech_routine_started, RoutineTone.BUSY),
        REPEATED(R.string.speech_routine_repeat, RoutineTone.PROBLEM),
        BUSY(R.string.speech_routine_busy, RoutineTone.PROBLEM),
        OFF(R.string.speech_routine_off, RoutineTone.PROBLEM),
        HELD(R.string.speech_routine_held, RoutineTone.PROBLEM),
        NONE(R.string.speech_routine_none, RoutineTone.PROBLEM),
        UNKNOWN(R.string.speech_routine_unknown, RoutineTone.PROBLEM),
        DONE(R.string.speech_routine_done, RoutineTone.DONE),
        NOT_MATCHED(R.string.speech_routine_not_met, RoutineTone.PROBLEM),
        UNREADABLE(R.string.speech_routine_unreadable, RoutineTone.PROBLEM),
        FAILED(R.string.speech_routine_failed, RoutineTone.PROBLEM),
        INTERRUPTED(R.string.speech_routine_interrupted, RoutineTone.PROBLEM),
        STILL_RUNNING(R.string.speech_routine_running, RoutineTone.DONE),
        NO_RESULT(R.string.speech_routine_waiting, RoutineTone.PROBLEM),
    }

    /**
     * The routines that hold the phrase [source] and are switched off, to say so when it started none. With
     * [ownStarters] a phrase or alias counts too, and a starter that is switched off; else only the stored source of a
     * routine that is off.
     */
    fun off(
        routines: List<Routine>, source: String, ownStarters: Boolean, normalize: (String?) -> String,
    ): List<Routine> {
        fun speech(r: Routine) = r.triggers.filter { it.kind == TriggerKind.SPEECH }
        if (!ownStarters) return routines.filter { r -> !r.enabled && speech(r).any { it.source == source } }
        val heard = normalize(source)
        if (heard.isEmpty()) return emptyList()
        return routines.filter { r ->
            speech(r).any { t ->
                (!r.enabled || !t.enabled) && (RoutinePhrases.names(t) + t.source).any { normalize(it) == heard }
            }
        }
    }

    /**
     * What an event at [time] meets, read before its run can have begun: the same rules drop it there. [queued] is the run
     * that was queued last before this event; with another word and not yet admitted, it runs first, and this event is then
     * compared with it and not with [accepted] or [last].
     */
    fun atStart(
        time: Long, accepted: AcceptedRun?, last: RoutineRunRecord?, spoken: SpeechAction = SpeechAction.TOGGLE,
        queued: QueuedRun? = null,
    ): Status = when {
        queued != null && queued.spoken != spoken && queued.eventTime > (accepted?.eventTime ?: Long.MIN_VALUE) &&
            time - queued.eventTime in 0 until RoutineExecution.MAX_AGE_MS -> Status.STARTED
        accepted != null && accepted.direction == RunDirection.SCAN && accepted.spoken == spoken &&
            time - accepted.eventTime in 0 until RoutineExecution.SCAN_DEBOUNCE_MS -> Status.REPEATED
        // a run of the same direction and word keeps its place, so this event is not queued behind it
        last != null && last.state == RunState.RUNNING && last.spoken == spoken &&
            time - last.eventTime in 0 until RoutineExecution.MAX_AGE_MS -> Status.BUSY
        else -> Status.STARTED
    }

    /** The outcome of the event at [time]; null while it is not known. */
    fun result(time: Long, record: RoutineRunRecord?): Status? {
        if (record == null || record.eventTime < time) return null
        return when (record.state) {
            RunState.RUNNING -> null
            RunState.DONE ->
                if (record.actions.all { it.status == ActionStatus.SENT || it.status == ActionStatus.ALREADY }) Status.DONE
                else Status.FAILED
            RunState.CHECKS_NOT_MATCHED -> Status.NOT_MATCHED
            RunState.CHECKS_UNREADABLE -> Status.UNREADABLE
            RunState.INTERRUPTED -> Status.INTERRUPTED
        }
    }

    /** What is said when the wait is over without an outcome. */
    fun late(time: Long, record: RoutineRunRecord?): Status =
        if (record != null && record.eventTime >= time && record.state == RunState.RUNNING) Status.STILL_RUNNING
        else Status.NO_RESULT

    /** The text for a run that the checks stopped when it cannot be named which ones: unmet or not readable. */
    fun withoutChecks(status: Status): Int =
        if (status == Status.UNREADABLE) R.string.speech_routine_conditions_unread else R.string.speech_routine_not_checked

    fun tone(statuses: Collection<Status>): RoutineTone = when {
        RoutineTone.BUSY in statuses.map { it.tone } -> RoutineTone.BUSY
        statuses.all { it.tone == RoutineTone.DONE } -> RoutineTone.DONE
        else -> RoutineTone.PROBLEM
    }
}
