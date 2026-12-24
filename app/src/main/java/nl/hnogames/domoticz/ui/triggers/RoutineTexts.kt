package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineMigration
import nl.hnogames.domoticz.triggers.routine.RoutineReason

/** The strings of the routine model. */
object RoutineTexts {
    fun name(c: Context, name: String?): String = name?.takeIf { it.isNotBlank() } ?: c.getString(R.string.routine_unnamed)

    fun name(c: Context, entry: RoutineEntry): String = name(
        c, when (entry) {
            is RoutineEntry.Ready -> entry.routine.name
            is RoutineEntry.Blocked -> entry.name
        }
    )

    fun names(c: Context, names: List<String>): String = names.joinToString(", ") { name(c, it) }

    fun usedBy(c: Context, used: UsedBy): String = when (used) {
        is UsedBy.Routines -> c.getString(R.string.routine_used_by, names(c, used.names))
        UsedBy.Held -> c.getString(R.string.routine_held)
        UsedBy.Unknown -> c.getString(R.string.routine_maybe_used)
    }

    fun whenLine(c: Context, t: RoutineTriggerLine): String {
        val kind = TriggerTexts.kindName(c, t.kind)
        val name = t.name?.let { TriggerKindUi.shownName(t.kind, it).ifBlank { kind } } ?: c.getString(R.string.routine_trigger_missing)
        val events = t.events.joinToString(", ") { event(c, t.kind, it) }
        return c.getString(R.string.routine_when_line, kind, name, events)
    }

    private fun event(c: Context, kind: TriggerKind, e: TriggerEvent) = c.getString(
        when (e) {
            TriggerEvent.FIRE -> if (kind == TriggerKind.SPEECH) R.string.routine_event_said else R.string.routine_event_fire
            TriggerEvent.ENTER -> R.string.routine_event_enter
            TriggerEvent.EXIT -> R.string.routine_event_exit
            TriggerEvent.CONNECT -> R.string.routine_event_connect
            TriggerEvent.DISCONNECT -> R.string.routine_event_disconnect
        }
    )

    fun onlyIf(c: Context, checks: List<RoutineCheck>): String =
        if (checks.isEmpty()) c.getString(R.string.routine_always) else checks.joinToString(", ") {
            when (it) {
                is RoutineCheck.TimeWindow -> c.getString(R.string.routine_check_time)
                is RoutineCheck.Weekdays -> c.getString(R.string.routine_check_days)
                is RoutineCheck.Night -> c.getString(R.string.routine_check_night)
                is RoutineCheck.SensorRange -> c.getString(R.string.routine_check_sensor, it.name)
            }
        }

    fun action(c: Context, a: RoutineAction): String = when (a.command) {
        RoutineCommand.FOLLOW_TRIGGER ->
            a.levelName?.let { c.getString(R.string.routine_action_follow_level, a.name, it) }
                ?: c.getString(R.string.routine_action_follow, a.name)
        RoutineCommand.ON -> c.getString(R.string.routine_action_on, a.name)
        RoutineCommand.OFF -> c.getString(R.string.routine_action_off, a.name)
        RoutineCommand.TOGGLE -> c.getString(R.string.routine_action_toggle, a.name)
        RoutineCommand.LEVEL, RoutineCommand.SETPOINT, RoutineCommand.SELECTOR_LEVEL, RoutineCommand.COLOR ->
            c.getString(R.string.routine_action_set, a.name)
    }

    fun note(c: Context, n: RoutineNote, offKinds: List<TriggerKind>): String = if (n == RoutineNote.MASTER_KINDS_OFF) {
        c.getString(R.string.routine_note_kinds_off, offKinds.joinToString(", ") { TriggerTexts.kindName(c, it) })
    } else c.getString(
        when (n) {
            // handled above
            RoutineNote.MASTER_KINDS_OFF -> R.string.routine_note_kinds_off
            RoutineNote.DAMAGED -> R.string.routine_note_damaged
            RoutineNote.NEEDS_NEWER -> R.string.routine_note_newer
            RoutineNote.MISSING_TRIGGER -> R.string.routine_note_missing_trigger
            RoutineNote.MISSING_SERVER -> R.string.routine_note_missing_server
            RoutineNote.MASTER_OFF -> R.string.routine_note_master_off
            RoutineNote.TRIGGER_OFF -> R.string.routine_note_trigger_off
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
            r.other?.takeIf { it.isNotBlank() }?.let { c.getString(R.string.routine_reason_replaced_by, it) }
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
        val age = TriggerTexts.age(c, TriggerRowUi.Status(run.age, run.amount, TriggerEvent.FIRE, nl.hnogames.domoticz.triggers.TriggerOutcome.SENT))
        return c.getString(R.string.trigger_last_run, text, age)
    }

    fun refusal(c: Context, r: RoutineConversion.Refusal): String = c.getString(
        when (r) {
            RoutineConversion.Refusal.LIST_UNREADABLE -> R.string.routine_no_list
            RoutineConversion.Refusal.NO_DEVICE -> R.string.routine_no_device
            RoutineConversion.Refusal.NO_ID, RoutineConversion.Refusal.CHANGED -> R.string.routine_no_changed
            RoutineConversion.Refusal.PASSWORD -> R.string.routine_no_password
            RoutineConversion.Refusal.USED -> R.string.routine_no_used
            RoutineConversion.Refusal.UNKNOWN_CLAIM -> R.string.routine_maybe_used
            RoutineConversion.Refusal.SHARED -> R.string.routine_no_shared
            RoutineConversion.Refusal.SERVER_MISSING -> R.string.trigger_refused_server_missing
            RoutineConversion.Refusal.FOLLOWS_ACTIVE -> R.string.routine_no_follows_active
            RoutineConversion.Refusal.DEVICE_UNREADABLE -> R.string.routine_no_device_read
            RoutineConversion.Refusal.LOCK -> R.string.routine_no_lock
            RoutineConversion.Refusal.PROTECTED -> R.string.routine_no_protected
            RoutineConversion.Refusal.MEMBER_GUARDED -> R.string.routine_no_member
            RoutineConversion.Refusal.MEMBERS_UNREADABLE -> R.string.routine_no_members_read
            RoutineConversion.Refusal.LEVEL_GONE -> R.string.routine_no_level
            RoutineConversion.Refusal.OLD_VALUE -> R.string.routine_no_old_value
        }
    )

    /** The kind of a claim as its name; [kind] is a [TriggerKind] name. */
    fun claim(c: Context, kind: TriggerKind, name: String): String = c.getString(R.string.routine_claim_line, TriggerTexts.kindName(c, kind), name)
}
