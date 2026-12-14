package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.color.ColorNames
import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.MonthDay
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** The fields of a switch or scene timer the formatters need. [days] is the Domoticz day mask: bit 0 Monday to bit 6 Sunday, 0x80 every day, 0x100 Mon-Fri, 0x200 Sat-Sun. */
data class TimerSpec(
    val type: Int,
    val time: String?,
    val days: Int,
    val mDay: Int,
    val month: Int,
    val occurrence: Int,
    val cmd: Int,
    val level: Int,
    val color: String?,
    val random: Boolean,
    val date: String?,
    val active: Boolean,
    val idx: Int = 0
) {
    companion object {
        fun from(t: SwitchTimerInfo) = TimerSpec(
            type = t.type, time = t.time, days = t.days, mDay = t.monthDay, month = t.month, occurrence = t.occurence,
            cmd = t.cmd, level = t.level, color = t.color, random = t.randomness, date = t.date, active = t.isActive, idx = t.idx
        )
    }
}

data class TimerRow(val title: UiText, val schedule: UiText, val action: UiText, val random: Boolean, val active: Boolean)

/** Domoticz timer types and day masks, as the server sends them. */
internal object TimerTypes {
    const val ON_TIME = 2
    const val FIXED = 5
    const val ODD_DAYS = 6
    const val EVEN_DAYS = 7
    const val ODD_WEEKS = 8
    const val EVEN_WEEKS = 9
    const val MONTHLY = 10
    const val MONTHLY_WEEKDAY = 11
    const val YEARLY = 12
    const val YEARLY_WEEKDAY = 13

    const val EVERY_DAY = 0x80
    const val WORKING_DAYS = 0x100
    const val WEEKEND = 0x200
    const val ALL_DAYS = 0x7F
    const val MON_TO_FRI = 0x1F
    const val SAT_SUN = 0x60

    /** Relative to the sun: sunrise, sunset (0, 1, 3, 4), sun at south and the twilights (14..27). */
    fun isSun(type: Int) = type in SUN_TYPES || type in 14..27

    private val SUN_TYPES = setOf(0, 1, 3, 4)

    fun label(type: Int): Int = when (type) {
        0 -> R.string.timer_before_sunrise
        1 -> R.string.timer_after_sunrise
        2 -> R.string.timer_ontime
        3 -> R.string.timer_before_sunset
        4 -> R.string.timer_after_sunset
        5 -> R.string.timer_fixed
        6 -> R.string.odd_day_numbers
        7 -> R.string.even_day_numbers
        8 -> R.string.odd_week_numbers
        9 -> R.string.even_week_numbers
        10 -> R.string.monthly
        11 -> R.string.monthly_weekday
        12 -> R.string.yearly
        13 -> R.string.yearly_weekday
        14 -> R.string.before_sun_at_south
        15 -> R.string.after_sun_at_south
        16 -> R.string.before_civil_twilight_start
        17 -> R.string.after_civil_twilight_start
        18 -> R.string.before_civil_twilight_end
        19 -> R.string.after_civil_twilight_end
        20 -> R.string.before_nautical_twilight_start
        21 -> R.string.after_nautical_twilight_start
        22 -> R.string.before_nautical_twilight_end
        23 -> R.string.after_nautical_twilight_end
        24 -> R.string.before_austronomical_twilight_start
        25 -> R.string.after_austronomical_twilight_start
        26 -> R.string.before_austronomical_twilight_end
        27 -> R.string.after_austronomical_twilight_end
        else -> R.string.notapplicable
    }

    fun occurrenceLabel(n: Int): Int? = when (n) {
        1 -> R.string.first
        2 -> R.string.second
        3 -> R.string.third
        4 -> R.string.fourth
        5 -> R.string.last
        else -> null
    }

    /** Whether the day mask [days] includes [dow] (the special masks included). */
    fun allows(days: Int, dow: DayOfWeek): Boolean = when {
        days and EVERY_DAY != 0 -> true
        days and WORKING_DAYS != 0 && dow.value <= 5 -> true
        days and WEEKEND != 0 && dow.value >= 6 -> true
        else -> days and (1 shl (dow.value - 1)) != 0
    }

    /** "yyyy-MM-dd", else "MM-dd-yyyy" ("/" works as the separator too); a trailing time is ignored. Null when blank or neither. */
    fun fixedDate(raw: String?): LocalDate? {
        val s = raw?.trim()?.substringBefore(' ')?.substringBefore('T')?.takeIf { it.isNotEmpty() }?.replace('/', '-') ?: return null
        return try {
            LocalDate.parse(s, DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT))
        } catch (e: Exception) {
            try {
                LocalDate.parse(s, DateTimeFormatter.ofPattern("MM-dd-uuuu", Locale.ROOT))
            } catch (e2: Exception) {
                null
            }
        }
    }
}

object TimerFormatter {
    private const val PLACEHOLDER_YEAR = 2000 // a leap year, so 29 February formats

    /**
     * [dimmer]: the timer belongs to a dimmer, so a level above 0 is a "set level" action (other devices store a level too, but it means nothing).
     * [levelNames]: the selector level names; a level above 0 then shows the name at index level / 10 (as [LogFormatter] does).
     * [dayMonth] gives the day-month pattern of a locale for yearly timers.
     */
    fun format(t: TimerSpec, locale: Locale, dimmer: Boolean = false, dayMonth: DayMonthPattern = DayMonthPattern.PLATFORM,
        levelNames: List<String>? = null
    ): TimerRow = TimerRow(
        title = title(t),
        schedule = schedule(t, locale, dayMonth),
        action = action(t, dimmer, levelNames),
        random = t.random,
        active = t.active
    )

    private fun title(t: TimerSpec): UiText {
        val time = t.time?.trim().orEmpty()
        if (!TimerTypes.isSun(t.type)) return UiText.Raw(time)
        val label = UiText.Res(TimerTypes.label(t.type))
        return if (isZeroOffset(time)) label else UiText.Join(listOf(label, UiText.Raw(time)), " ")
    }

    private fun isZeroOffset(time: String) = time.isEmpty() || time.all { it == '0' || it == ':' }

    private fun action(t: TimerSpec, dimmer: Boolean, levelNames: List<String>?): UiText {
        if (t.cmd == 1) return UiText.Res(R.string.button_state_off)
        val color = LogFormatter.colorOf(t.color)
        return when {
            color != null -> UiText.Res(ColorNames.of(color))
            t.level > 0 && levelNames?.getOrNull(t.level / 10) != null -> UiText.Raw(levelNames!![t.level / 10])
            dimmer && t.level > 0 -> UiText.Res(R.string.history_set_level, t.level)
            else -> UiText.Res(R.string.button_state_on)
        }
    }

    private fun schedule(t: TimerSpec, locale: Locale, dayMonth: DayMonthPattern): UiText {
        if (t.type == TimerTypes.FIXED && !t.date.isNullOrBlank()) {
            val d = TimerTypes.fixedDate(t.date) ?: return UiText.Raw(t.date.trim())
            return UiText.Raw(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(d))
        }
        return when (t.type) {
            TimerTypes.ODD_DAYS, TimerTypes.EVEN_DAYS -> UiText.Res(TimerTypes.label(t.type))
            TimerTypes.ODD_WEEKS, TimerTypes.EVEN_WEEKS ->
                if (t.days == 0) UiText.Res(TimerTypes.label(t.type))
                else UiText.Join(listOf(UiText.Res(TimerTypes.label(t.type)), days(t.days, locale)), " ")
            TimerTypes.MONTHLY -> UiText.Res(R.string.timer_month_day, t.mDay)
            TimerTypes.MONTHLY_WEEKDAY -> UiText.Res(R.string.timer_month_weekday, occurrence(t.occurrence), dayNames(t.days, locale))
            TimerTypes.YEARLY -> UiText.Res(R.string.timer_year_day, monthDay(t, locale, dayMonth))
            TimerTypes.YEARLY_WEEKDAY -> UiText.Res(
                R.string.timer_year_weekday, occurrence(t.occurrence), dayNames(t.days, locale), monthName(t.month, locale)
            )
            else -> days(t.days, locale)
        }
    }

    private fun occurrence(n: Int): UiText = TimerTypes.occurrenceLabel(n)?.let { UiText.Res(it) } ?: UiText.Raw(n.toString())

    private fun days(mask: Int, locale: Locale): UiText = when {
        mask and TimerTypes.EVERY_DAY != 0 || mask == TimerTypes.ALL_DAYS -> UiText.Res(R.string.timer_every_days)
        mask and TimerTypes.WORKING_DAYS != 0 || mask == TimerTypes.MON_TO_FRI -> UiText.Res(R.string.timer_working_days)
        mask and TimerTypes.WEEKEND != 0 || mask == TimerTypes.SAT_SUN -> UiText.Res(R.string.timer_weekend)
        else -> dayNames(mask, locale)
    }

    /** Short weekday names of [mask], starting at the first day of the week of [locale]. */
    private fun dayNames(mask: Int, locale: Locale): UiText {
        val first = WeekFields.of(locale).firstDayOfWeek
        val names = (0 until 7).map { first.plus(it.toLong()) }
            .filter { mask and (1 shl (it.value - 1)) != 0 }
            .map { it.getDisplayName(TextStyle.SHORT, locale) }
        return UiText.Raw(names.joinToString(", "))
    }

    private fun monthName(month: Int, locale: Locale): UiText =
        if (month in 1..12) UiText.Raw(Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, locale)) else UiText.Raw("")

    /** The day and month of the timer in the pattern of [dayMonth], else the medium date pattern of [locale] without its year. */
    private fun monthDay(t: TimerSpec, locale: Locale, dayMonth: DayMonthPattern): UiText {
        if (t.month !in 1..12) return UiText.Raw("")
        val md = MonthDay.of(t.month, t.mDay.coerceIn(1, Month.of(t.month).length(true)))
        return UiText.Raw(dayMonth(md.atYear(PLACEHOLDER_YEAR), locale, dayMonth))
    }

    /** [date] as day and month (no year) in the pattern of [dayMonth], else the medium date pattern of [locale] without its year. */
    internal fun dayMonth(date: LocalDate, locale: Locale, dayMonth: DayMonthPattern = DayMonthPattern.PLATFORM): String {
        val given = dayMonth.patternOf(locale)?.takeIf { it.isNotBlank() }
        if (given != null) {
            try {
                return DateTimeFormatter.ofPattern(given, locale).format(date)
            } catch (e: Exception) {
                // fall through to the stripped pattern
            }
        }
        return DateTimeFormatter.ofPattern(strippedPattern(locale), locale).format(date)
    }

    /** The medium date pattern without its year; "d MMM" when stripping leaves a literal (pt "d 'de' MMM 'de'", ru "d MMM 'г'.") or nothing. */
    internal fun strippedPattern(locale: Locale): String {
        val medium = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.MEDIUM, null, IsoChronology.INSTANCE, locale)
        val stripped = medium
            .replace(Regex("""y+[年년]?[\s,./-]*"""), "")
            .trim().trimEnd(',', '/', '-', ' ').trimStart(',', '/', '-', ' ')
        return if (stripped.isEmpty() || '\'' in stripped) FALLBACK_PATTERN else stripped
    }

    private const val FALLBACK_PATTERN = "d MMM"
}

/** The pattern that shows the day and month of a locale, or null when unknown. */
fun interface DayMonthPattern {
    fun patternOf(locale: Locale): String?

    companion object {
        /** Android's best pattern for "dMMM"; null off Android (plain JVM tests), which makes the formatter strip the medium date pattern. */
        val PLATFORM = DayMonthPattern { locale ->
            try {
                android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM")
            } catch (e: RuntimeException) {
                null
            }
        }
    }
}
