package nl.hnogames.domoticz.ui.graph

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The unit of a time tick step. */
enum class TickUnit { MINUTE, HOUR, DAY, WEEK, MONTH, YEAR }

/** A step of [count] [unit]s; [approxMs] is its longest length, used to pick a step that leaves room for the labels. */
class TimeStep(val unit: TickUnit, val count: Int, val approxMs: Long)

/** The ticks of a time axis ([ticks] ascending, all inside the range), their [step] and the [skeleton] of their labels. */
class TimeAxis(val ticks: LongArray, val step: TimeStep, val skeleton: String)

/**
 * Time axis math. Times are server time read as UTC (see SparkMath.parseDate), so every boundary is a UTC boundary: hours,
 * days, Mondays, month starts, Januaries. No Android types: the label pattern of a skeleton is injected, see [TimeFormatters].
 */
object TimeTicks {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR
    private const val MONTH_MAX = 31 * DAY

    /** 1970-01-01 was a Thursday: Monday 1969-12-29 is 3 days earlier, so a week aligned to Mondays is the epoch week shifted by 4 days. */
    private const val MONDAY_OFFSET = 4 * DAY

    /** From 5 minutes to 1 year; months and years are as long as they can be, so a chosen step never crowds the labels. */
    val STEPS: List<TimeStep> = listOf(
        TimeStep(TickUnit.MINUTE, 5, 5 * MIN), TimeStep(TickUnit.MINUTE, 10, 10 * MIN),
        TimeStep(TickUnit.MINUTE, 15, 15 * MIN), TimeStep(TickUnit.MINUTE, 30, 30 * MIN),
        TimeStep(TickUnit.HOUR, 1, HOUR), TimeStep(TickUnit.HOUR, 2, 2 * HOUR), TimeStep(TickUnit.HOUR, 3, 3 * HOUR),
        TimeStep(TickUnit.HOUR, 6, 6 * HOUR), TimeStep(TickUnit.HOUR, 12, 12 * HOUR),
        TimeStep(TickUnit.DAY, 1, DAY), TimeStep(TickUnit.DAY, 2, 2 * DAY),
        TimeStep(TickUnit.WEEK, 1, 7 * DAY),
        TimeStep(TickUnit.MONTH, 1, MONTH_MAX), TimeStep(TickUnit.MONTH, 3, 3 * MONTH_MAX), TimeStep(TickUnit.MONTH, 6, 6 * MONTH_MAX),
        TimeStep(TickUnit.YEAR, 1, 366 * DAY)
    )

    /**
     * The ticks of [t0]..[t1] for an axis [widthPx] wide whose labels need [minLabelPx] each: the smallest step that leaves
     * that room (the longest step when none does). [is24h] decides between "Hm" and "hm" labels. Empty ticks for an empty range.
     */
    @JvmStatic
    @JvmOverloads
    fun ticks(t0: Long, t1: Long, widthPx: Double, minLabelPx: Double, is24h: Boolean = true): TimeAxis {
        if (t1 <= t0 || !(widthPx > 0.0) || !(minLabelPx > 0.0)) return TimeAxis(LongArray(0), STEPS[0], skeleton(STEPS[0], t0, t1, is24h))
        val slots = Math.floor(widthPx / minLabelPx).coerceAtLeast(1.0)
        val wanted = (t1 - t0) / slots
        val step = STEPS.firstOrNull { it.approxMs >= wanted } ?: STEPS.last()
        return TimeAxis(alignedTicks(t0, t1, step), step, skeleton(step, t0, t1, is24h))
    }

    /** The label skeleton (as for android DateFormat.getBestDateTimePattern) that fits [step]. */
    @JvmStatic
    fun skeleton(step: TimeStep, t0: Long, t1: Long, is24h: Boolean): String = when (step.unit) {
        TickUnit.MINUTE -> if (is24h) "Hm" else "hm"
        TickUnit.HOUR -> if (t1 - t0 > DAY) (if (is24h) "dMMMHm" else "dMMMhm") else if (is24h) "Hm" else "hm"
        TickUnit.DAY, TickUnit.WEEK -> "dMMM"
        TickUnit.MONTH -> if (yearOf(t0) == yearOf(t1)) "MMM" else "MMMyy"
        TickUnit.YEAR -> "yyyy"
    }

    /** The ticks of [step] inside [t0]..[t1], on UTC boundaries. */
    @JvmStatic
    fun alignedTicks(t0: Long, t1: Long, step: TimeStep): LongArray {
        if (t1 < t0) return LongArray(0)
        val out = ArrayList<Long>()
        when (step.unit) {
            TickUnit.MINUTE, TickUnit.HOUR, TickUnit.DAY, TickUnit.WEEK -> {
                val len = when (step.unit) {
                    TickUnit.MINUTE -> step.count * MIN
                    TickUnit.HOUR -> step.count * HOUR
                    TickUnit.DAY -> step.count * DAY
                    else -> 7 * DAY * step.count
                }
                val off = if (step.unit == TickUnit.WEEK) MONDAY_OFFSET else 0L
                var t = Math.floorDiv(t0 - off + len - 1, len) * len + off
                while (t <= t1) {
                    out.add(t)
                    t += len
                }
            }
            TickUnit.MONTH, TickUnit.YEAR -> {
                val months = if (step.unit == TickUnit.YEAR) 12 * step.count else step.count
                val at0 = LocalDateTime.ofInstant(Instant.ofEpochMilli(t0), ZoneOffset.UTC)
                var m = at0.year.toLong() * 12 + (at0.monthValue - 1)
                m = Math.floorDiv(m + months - 1, months.toLong()) * months // Januaries for years, Jan/Apr/Jul/Oct for 3 months
                var t = monthStart(m)
                while (t < t0) {
                    m += months
                    t = monthStart(m)
                }
                while (t <= t1) {
                    out.add(t)
                    m += months
                    t = monthStart(m)
                }
            }
        }
        return out.toLongArray()
    }

    /** Midnight UTC of the first day of month [m], counted as year * 12 + (month - 1). */
    private fun monthStart(m: Long): Long =
        LocalDate.of(Math.floorDiv(m, 12L).toInt(), Math.floorMod(m, 12L).toInt() + 1, 1).toEpochDay() * DAY

    private fun yearOf(t: Long): Int = LocalDateTime.ofInstant(Instant.ofEpochMilli(t), ZoneOffset.UTC).year

    /** [t] plus [months] calendar months in UTC, the day clamped to the month: Jan 31 + 1 month is Feb 28 (29 in a leap year). */
    @JvmStatic
    fun addMonths(t: Long, months: Int): Long =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(t), ZoneOffset.UTC).plusMonths(months.toLong()).toInstant(ZoneOffset.UTC).toEpochMilli()
}

/**
 * The label formatters of the time axis: one [DateTimeFormatter] per (locale, skeleton), made once, in the UTC zone (the
 * times are server time read as UTC). [resolver] turns a skeleton into a pattern; on Android that is
 * DateFormat.getBestDateTimePattern, kept out of this file. Safe to share between threads.
 */
class TimeFormatters(private val resolver: (Locale, String) -> String = { l, s -> fallbackPattern(l, s) }) {
    private val cache = HashMap<Pair<Locale, String>, DateTimeFormatter>()

    fun formatter(locale: Locale, skeleton: String): DateTimeFormatter = synchronized(cache) {
        cache.getOrPut(locale to skeleton) {
            val pattern = resolver(locale, skeleton)
            val f = try {
                DateTimeFormatter.ofPattern(pattern, locale)
            } catch (e: IllegalArgumentException) {
                DateTimeFormatter.ofPattern(fallbackPattern(locale, skeleton), locale) // a bad injected pattern
            }
            f.withZone(ZoneOffset.UTC)
        }
    }

    fun format(t: Long, locale: Locale, skeleton: String): String = formatter(locale, skeleton).format(Instant.ofEpochMilli(t))

    companion object {
        /** A pattern for the skeletons [TimeTicks] makes, for tests and for a missing resolver; the locale is not looked at. */
        @JvmStatic
        fun fallbackPattern(locale: Locale, skeleton: String): String = when (skeleton) {
            "Hm" -> "HH:mm"
            "hm" -> "h:mm a"
            "dMMM" -> "d MMM"
            "MMM" -> "MMM"
            "MMMyy" -> "MMM yy"
            "yyyy" -> "yyyy"
            "MMMyyyy" -> "MMM yyyy"
            "dMMMHm" -> "d MMM HH:mm"
            "dMMMhm" -> "d MMM h:mm a"
            else -> skeleton
        }
    }
}
