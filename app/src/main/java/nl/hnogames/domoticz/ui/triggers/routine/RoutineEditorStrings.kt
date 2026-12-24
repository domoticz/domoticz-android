package nl.hnogames.domoticz.ui.triggers.routine

import android.content.Context
import android.text.format.DateFormat
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.ui.device.color.ColorNames
import nl.hnogames.domoticz.triggers.routine.RoutineRefusal
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** The sentences of the editor for the values of the pure classes. */
object RoutineEditorStrings {
    fun source(c: Context, r: RoutineSourceRules.Refusal): String = c.getString(
        when (r) {
            RoutineSourceRules.Refusal.NO_ID -> R.string.routine_source_no_id
            RoutineSourceRules.Refusal.PASSWORD -> R.string.routine_no_password
            RoutineSourceRules.Refusal.LOCK -> R.string.routine_no_lock
            RoutineSourceRules.Refusal.PROTECTED -> R.string.routine_no_protected
            RoutineSourceRules.Refusal.MEMBER_GUARDED -> R.string.routine_no_member
            RoutineSourceRules.Refusal.MEMBERS_UNREADABLE -> R.string.routine_no_members_read
            RoutineSourceRules.Refusal.SHARED -> R.string.routine_no_shared
            RoutineSourceRules.Refusal.FOLLOWS_ACTIVE -> R.string.routine_no_follows_active
            RoutineSourceRules.Refusal.USED -> R.string.routine_no_used
            RoutineSourceRules.Refusal.CLAIMS_UNREADABLE -> R.string.routine_maybe_used
            RoutineSourceRules.Refusal.CANNOT_CHECK -> R.string.routine_source_cannot_check
        }
    )

    fun refusal(c: Context, r: RoutineRefusal): String = c.getString(
        when (r) {
            RoutineRefusal.MISSING -> R.string.routine_note_device_missing
            RoutineRefusal.LOCK -> R.string.routine_no_lock
            RoutineRefusal.PROTECTED -> R.string.routine_no_protected
            RoutineRefusal.MEMBER_GUARDED -> R.string.routine_no_member
            RoutineRefusal.MEMBERS_UNREADABLE -> R.string.routine_refused_members_read
            RoutineRefusal.UNSUPPORTED -> R.string.routine_refused_unsupported
            RoutineRefusal.CODE_SERVER -> R.string.routine_refused_code_server
            else -> R.string.routine_refused_other
        }
    )

    fun issue(c: Context, p: RoutineIssue.Problem): String = when (p) {
        RoutineIssue.Problem.NO_SOURCE -> c.getString(R.string.routine_issue_no_source)
        RoutineIssue.Problem.NO_EVENT -> c.getString(R.string.routine_issue_no_event)
        RoutineIssue.Problem.DUPLICATE_SOURCE -> c.getString(R.string.routine_issue_duplicate)
        RoutineIssue.Problem.NO_ACTION -> c.getString(R.string.routine_issue_no_action)
        RoutineIssue.Problem.TOO_MANY_ACTIONS -> c.getString(R.string.routine_issue_too_many, Routine.MAX_ACTIONS)
        RoutineIssue.Problem.NO_SERVER -> c.getString(R.string.routine_server_needed)
        RoutineIssue.Problem.EMPTY_WINDOW -> c.getString(R.string.routine_issue_empty_window)
        RoutineIssue.Problem.NO_WEEKDAY -> c.getString(R.string.routine_issue_no_weekday)
        RoutineIssue.Problem.BAD_LEVEL -> c.getString(R.string.routine_issue_level)
        RoutineIssue.Problem.BAD_SETPOINT -> c.getString(R.string.routine_issue_setpoint)
        RoutineIssue.Problem.NO_SELECTOR_LEVEL -> c.getString(R.string.routine_issue_selector)
        RoutineIssue.Problem.BAD_COLOR -> c.getString(R.string.routine_issue_color)
        RoutineIssue.Problem.BAD_SENSOR_RANGE -> c.getString(R.string.routine_issue_sensor_range)
        RoutineIssue.Problem.NIGHT_NEVER -> c.getString(R.string.routine_issue_night_never)
        RoutineIssue.Problem.BAD_NIGHT_OFFSET -> c.getString(R.string.routine_issue_night_offset)
        RoutineIssue.Problem.COMMAND_NOT_OFFERED -> c.getString(R.string.routine_issue_command)
        // the editor says which refusal
        RoutineIssue.Problem.REFUSED_TARGET -> c.getString(R.string.routine_refused_other)
        RoutineIssue.Problem.NEEDS_CONFIRMATION -> c.getString(R.string.routine_needs_confirmation)
        RoutineIssue.Problem.VOICE_ONLY_LOCK -> c.getString(R.string.routine_issue_voice_only_lock)
    }

    fun event(c: Context, kind: TriggerKind, e: TriggerEvent, spoken: SpeechAction): String = when (spoken) {
        SpeechAction.ON -> c.getString(R.string.routine_event_said_on)
        SpeechAction.OFF -> c.getString(R.string.routine_event_said_off)
        SpeechAction.TOGGLE -> event(c, kind, e)
    }

    fun event(c: Context, kind: TriggerKind, e: TriggerEvent): String = c.getString(
        when (e) {
            TriggerEvent.FIRE -> if (kind == TriggerKind.SPEECH) R.string.routine_event_said else R.string.routine_event_fire
            TriggerEvent.ENTER -> R.string.routine_event_enter
            TriggerEvent.EXIT -> R.string.routine_event_exit
            TriggerEvent.CONNECT -> R.string.routine_event_connect
            TriggerEvent.DISCONNECT -> R.string.routine_event_disconnect
        }
    )

    fun command(c: Context, command: RoutineCommand): String = c.getString(
        when (command) {
            RoutineCommand.ON -> R.string.routine_command_on
            RoutineCommand.OFF -> R.string.routine_command_off
            RoutineCommand.TOGGLE -> R.string.routine_command_toggle
            RoutineCommand.LEVEL -> R.string.routine_command_level
            RoutineCommand.SETPOINT -> R.string.routine_command_setpoint
            RoutineCommand.SELECTOR_LEVEL -> R.string.routine_command_selector
            RoutineCommand.COLOR -> R.string.routine_command_color
            RoutineCommand.FOLLOW_TRIGGER -> R.string.routine_command_follow
        }
    )

    /** A check in one line. */
    fun check(c: Context, check: RoutineCheck, texts: RoutineEditorTexts, locale: Locale): String = when (check) {
        is RoutineCheck.TimeWindow -> c.getString(R.string.routine_time_title, texts.window(check))
        is RoutineCheck.Weekdays -> c.getString(
            R.string.routine_days_title,
            weekOrder(locale).filter { it.value in check.days }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) },
        )
        is RoutineCheck.Night -> c.getString(R.string.routine_night_title)
        is RoutineCheck.SensorRange -> c.getString(R.string.routine_check_sensor, check.name)
    }

    /** The bounds of a sensor check: "5 °C to 15 °C". */
    fun range(c: Context, check: RoutineCheck.SensorRange, texts: RoutineEditorTexts, unit: String?): String {
        val min = check.min?.let { texts.amount(it, unit) }
        val max = check.max?.let { texts.amount(it, unit) }
        return when {
            min != null && max != null -> c.getString(R.string.routine_range_between, min, max)
            min != null -> c.getString(R.string.routine_range_min, min)
            else -> c.getString(R.string.routine_range_max, max.orEmpty())
        }
    }

    fun field(c: Context, field: String): String = when (field) {
        "Temp" -> c.getString(R.string.routine_field_temp)
        "Humidity" -> c.getString(R.string.routine_field_humidity)
        "Barometer" -> c.getString(R.string.routine_field_barometer)
        "SetPoint" -> c.getString(R.string.routine_field_setpoint)
        "Usage" -> c.getString(R.string.routine_field_usage)
        "CounterToday" -> c.getString(R.string.routine_field_today)
        "DewPoint" -> c.getString(R.string.routine_field_dewpoint)
        "Chill" -> c.getString(R.string.routine_field_chill)
        "Speed" -> c.getString(R.string.routine_field_speed)
        "Direction" -> c.getString(R.string.routine_field_direction)
        "UVI" -> c.getString(R.string.routine_field_uvi)
        "Rain" -> c.getString(R.string.routine_field_rain)
        "Visibility" -> c.getString(R.string.routine_field_visibility)
        "Data" -> c.getString(R.string.routine_field_data)
        else -> field
    }

    fun inputError(c: Context, e: CheckInputError): String = c.getString(
        when (e) {
            CheckInputError.NUMBER -> R.string.routine_input_number
            CheckInputError.OFFSET -> R.string.routine_input_offset
            CheckInputError.AGE -> R.string.routine_input_age
            CheckInputError.NO_BOUND -> R.string.routine_input_no_bound
            CheckInputError.BOUNDS -> R.string.routine_input_bounds
        }
    )

    fun weekOrder(locale: Locale): List<DayOfWeek> = WeekFields.of(locale).firstDayOfWeek.let { first ->
        (0L..6L).map { first.plus(it) }
    }

    fun texts(c: Context, locale: Locale): RoutineEditorTexts {
        // the formats are filled in by RoutineEditorTexts
        fun raw(id: Int) = c.resources.getText(id).toString()
        return RoutineEditorTexts(
            RoutineEditorTexts.Strings(
                window = raw(R.string.routine_window),
                nextDay = raw(R.string.routine_window_next_day),
                action = raw(R.string.routine_value_line),
                percent = raw(R.string.routine_value_percent),
                degrees = raw(R.string.routine_value_degrees),
                on = raw(R.string.routine_command_on),
                off = raw(R.string.routine_command_off),
                toggle = raw(R.string.routine_command_toggle),
                followTrigger = raw(R.string.routine_command_follow),
                noValue = raw(R.string.routine_no_value),
                colorValue = raw(R.string.routine_value_color),
            ),
            locale,
            DateFormat.is24HourFormat(c),
            colorName = { c.getString(ColorNames.of(it)) },
        )
    }
}
