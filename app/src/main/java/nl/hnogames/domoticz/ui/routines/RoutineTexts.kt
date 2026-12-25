package nl.hnogames.domoticz.ui.routines

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.RoutineAction
import nl.hnogames.domoticz.routines.engine.RoutineCheck
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineMigration
import nl.hnogames.domoticz.routines.engine.RoutineReason

/** The strings of the routine model. */
object RoutineTexts {
    fun name(c: Context, name: String?): String = shown(name) ?: c.getString(R.string.routine_unnamed)

    /** A routine name as put on screen: it may come from an import, see [StarterDisplayText]. Null when there is none. */
    fun shown(name: String?): String? = name?.takeIf { it.isNotBlank() }?.let { StarterDisplayText.of(it) }

    fun name(c: Context, entry: RoutineEntry): String = name(
        c, when (entry) {
            is RoutineEntry.Ready -> entry.routine.name
            is RoutineEntry.Blocked -> entry.name
        }
    )

    fun names(c: Context, names: List<String>): String = names.joinToString(", ") { name(c, it) }

    fun usedBy(c: Context, routines: List<String>): String = c.getString(R.string.routine_used_by, names(c, routines))

    fun whenLine(c: Context, t: RoutineStarterLine): String {
        val kind = StarterTexts.kindName(c, t.kind)
        val name = t.name?.let { StarterKindUi.shownName(t.kind, it).ifBlank { kind } } ?: c.getString(R.string.routine_starter_missing)
        val events = t.events.joinToString(", ") { event(c, t.kind, it) }
        return c.getString(R.string.routine_when_line, kind, name, events)
    }

    private fun event(c: Context, kind: StarterKind, e: StarterEvent) = c.getString(
        when (e) {
            StarterEvent.FIRE -> if (kind == StarterKind.SPEECH) R.string.routine_event_said else R.string.routine_event_fire
            StarterEvent.ENTER -> R.string.routine_event_enter
            StarterEvent.EXIT -> R.string.routine_event_exit
            StarterEvent.CONNECT -> R.string.routine_event_connect
            StarterEvent.DISCONNECT -> R.string.routine_event_disconnect
        }
    )

    fun onlyIf(c: Context, checks: List<RoutineCheck>): String =
        if (checks.isEmpty()) c.getString(R.string.routine_always) else checks.joinToString(", ") {
            when (it) {
                is RoutineCheck.TimeWindow -> c.getString(R.string.routine_check_time)
                is RoutineCheck.Weekdays -> c.getString(R.string.routine_check_days)
                is RoutineCheck.Night -> c.getString(R.string.routine_check_night)
                is RoutineCheck.SensorRange -> c.getString(R.string.routine_check_sensor, StarterDisplayText.of(it.name))
            }
        }

    fun action(c: Context, a: RoutineAction): String {
        val name = StarterDisplayText.of(a.name)
        return when (a.command) {
        RoutineCommand.FOLLOW_TRIGGER ->
            a.levelName?.let { c.getString(R.string.routine_action_follow_level, name, StarterDisplayText.of(it)) }
                ?: c.getString(R.string.routine_action_follow, name)
        RoutineCommand.ON -> c.getString(R.string.routine_action_on, name)
        RoutineCommand.OFF -> c.getString(R.string.routine_action_off, name)
        RoutineCommand.TOGGLE -> c.getString(R.string.routine_action_toggle, name)
        RoutineCommand.LEVEL, RoutineCommand.SETPOINT, RoutineCommand.SELECTOR_LEVEL, RoutineCommand.COLOR ->
            c.getString(R.string.routine_action_set, name)
    }
    }

    fun note(c: Context, n: RoutineNote, offKinds: List<StarterKind>): String = if (n == RoutineNote.MASTER_KINDS_OFF) {
        c.getString(R.string.routine_note_kinds_off, offKinds.joinToString(", ") { StarterTexts.kindName(c, it) })
    } else c.getString(
        when (n) {
            // handled above
            RoutineNote.MASTER_KINDS_OFF -> R.string.routine_note_kinds_off
            RoutineNote.DAMAGED -> R.string.routine_note_damaged
            RoutineNote.NEEDS_NEWER -> R.string.routine_note_newer
            RoutineNote.MISSING_STARTER -> R.string.routine_note_missing_starter
            RoutineNote.MISSING_SERVER -> R.string.routine_note_missing_server
            RoutineNote.MASTER_OFF -> R.string.routine_note_master_off
            RoutineNote.STARTER_OFF -> R.string.routine_note_starter_off
            RoutineNote.OFF -> R.string.routine_note_off
        }
    )

    /** Why a routine was left off when it was made from the old triggers. */
    fun reason(c: Context, r: RoutineReason): String = when (r.code) {
        RoutineMigration.NOTE_DUPLICATE -> c.getString(R.string.routine_reason_duplicate)
        RoutineMigration.NOTE_NO_ID -> c.getString(R.string.routine_reason_no_id)
        RoutineMigration.NOTE_BEACON_OFF -> c.getString(R.string.routine_reason_beacon_off)
        RoutineMigration.NOTE_DAMAGED_LIST -> c.getString(R.string.routine_reason_damaged_list)
        RoutineMigration.NOTE_UNKNOWN -> c.getString(R.string.routine_reason_unknown)
        RoutineMigration.NOTE_STARTER_IN_USE -> c.getString(R.string.routine_reason_starter_in_use)
        RoutineMigration.NOTE_IMPORTED -> c.getString(R.string.routine_reason_imported)
        RoutineMigration.NOTE_WAS_OFF -> c.getString(R.string.routine_reason_was_off)
        RoutineMigration.NOTE_OFF_IN_USE -> c.getString(R.string.routine_reason_off_starter_in_use)
        RoutineMigration.NOTE_OFF_UNKNOWN -> c.getString(R.string.routine_reason_off_starter_unknown)
        RoutineMigration.NOTE_REPLACED, RoutineMigration.NOTE_REPLACED_BY ->
            shown(r.other)?.let { c.getString(R.string.routine_reason_replaced_by, it) }
                ?: c.getString(R.string.routine_reason_replaced)
        else -> c.getString(R.string.routine_reason_other)
    }

    fun run(c: Context, run: RoutineRun?): String {
        if (run == null) return c.getString(R.string.routine_never_run)
        val text = c.getString(
            when (run.text) {
                RoutineRunText.RUNNING -> R.string.routine_run_running
                RoutineRunText.DONE -> R.string.routine_run_done
                RoutineRunText.FAILED -> R.string.routine_run_failed
                RoutineRunText.NO_MATCH -> R.string.routine_run_no_match
                RoutineRunText.UNREADABLE -> R.string.routine_run_unreadable
                RoutineRunText.INTERRUPTED -> R.string.routine_run_interrupted
            }
        )
        val age = StarterTexts.age(c, run.age, run.amount)
        return c.getString(R.string.starter_last_run, text, age)
    }

    /** A starter as "kind: name"; [kind] is a [StarterKind]. */
    fun starterLine(c: Context, kind: StarterKind, name: String): String = c.getString(R.string.routine_starter_line, StarterTexts.kindName(c, kind), name)
}
