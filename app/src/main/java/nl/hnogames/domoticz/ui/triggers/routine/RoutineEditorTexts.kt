package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale

/** The editor lines that are built from values. */
class RoutineEditorTexts(private val strings: Strings, private val locale: Locale, use24Hour: Boolean) {
    private val timeFormat = DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale)
        .withDecimalStyle(DecimalStyle.of(locale))

    /** Format strings: [window] takes start and end, [nextDay] a window, [action] a name and what it does. */
    data class Strings(
        val window: String,
        val nextDay: String,
        val action: String,
        val percent: String,
        val degrees: String,
        val on: String,
        val off: String,
        val toggle: String,
        val followTrigger: String,
        val color: String,
        val noValue: String,
    )

    fun window(check: RoutineCheck.TimeWindow): String {
        val window = String.format(locale, strings.window, time(check.startMinute), time(check.endMinute))
        return if (check.startMinute > check.endMinute) String.format(locale, strings.nextDay, window) else window
    }

    fun action(a: RoutineAction): String = String.format(
        locale, strings.action, a.name,
        when (a.command) {
            RoutineCommand.ON -> strings.on
            RoutineCommand.OFF -> strings.off
            RoutineCommand.TOGGLE -> strings.toggle
            RoutineCommand.LEVEL -> a.value?.let { String.format(locale, strings.percent, number(it)) } ?: strings.noValue
            RoutineCommand.SETPOINT -> a.value?.let { String.format(locale, strings.degrees, number(it)) } ?: strings.noValue
            RoutineCommand.SELECTOR_LEVEL -> a.levelName ?: strings.noValue
            RoutineCommand.COLOR -> strings.color
            RoutineCommand.FOLLOW_TRIGGER -> strings.followTrigger
        },
    )

    private fun time(minute: Int) = LocalTime.ofSecondOfDay(minute.mod(24 * 60) * 60L).format(timeFormat)

    private fun number(value: Double) =
        if (value % 1.0 == 0.0) String.format(locale, "%.0f", value) else String.format(locale, "%.1f", value)
}
