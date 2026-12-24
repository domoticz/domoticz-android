package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineColor
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.ui.device.color.ColorValue
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale

/** The editor lines that are built from values. */
class RoutineEditorTexts(
    private val strings: Strings, private val locale: Locale, use24Hour: Boolean,
    private val colorName: (ColorValue) -> String = { "" },
) {
    private val timeFormat = DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale)
        .withDecimalStyle(DecimalStyle.of(locale))

    /**
     * Format strings: [window] takes start and end, [nextDay] a window, [action] a name and what it does, [colorValue]
     * the name of a colour and its brightness.
     */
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
        val noValue: String,
        val colorValue: String = "%1\$s, %2\$s",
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
            RoutineCommand.COLOR -> color(a)
            RoutineCommand.FOLLOW_TRIGGER -> strings.followTrigger
        },
    )

    private fun color(a: RoutineAction): String {
        val colour = RoutineColor.decode(a.color) ?: return strings.noValue
        val brightness = RoutineColor.brightness(a.value) ?: return strings.noValue
        return String.format(
            locale, strings.colorValue, colorName(colour), String.format(locale, strings.percent, number(brightness.toDouble())),
        )
    }

    /** A sensor value with its unit, with no more decimals than it has, up to three. */
    fun amount(value: Double, unit: String?): String {
        val number = DecimalFormat("0.###", DecimalFormatSymbols.getInstance(locale)).format(value)
        return if (unit.isNullOrEmpty()) number else "$number $unit"
    }

    private fun time(minute: Int) = LocalTime.ofSecondOfDay(minute.mod(24 * 60) * 60L).format(timeFormat)

    private fun number(value: Double) =
        if (value % 1.0 == 0.0) String.format(locale, "%.0f", value) else String.format(locale, "%.1f", value)
}
