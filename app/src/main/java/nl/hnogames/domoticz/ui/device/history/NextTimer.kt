package nl.hnogames.domoticz.ui.device.history

import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.IsoFields

sealed interface NextFire {
    /** A clock timer that fires at [time]. */
    data class At(val time: LocalDateTime, val timer: TimerSpec) : NextFire

    /** A timer relative to the sun that fires on [date] (the time needs the sun times, which are not known here). */
    data class SunRelative(val date: LocalDate, val timer: TimerSpec) : NextFire

    data object None : NextFire
}

data class TimerSummary(val count: Int, val activeCount: Int, val next: NextFire)

object NextTimer {
    private const val HORIZON_DAYS = 2930 // a bit over 8 years: a yearly 29 February timer can be 8 years away (2096 to 2104)

    /**
     * The next timer to fire after now, among the active ones, searching day by day up to [HORIZON_DAYS] days. The earliest date
     * wins; on that date a clock timer wins over a sun timer. A sun timer counts from its first allowed day, today included,
     * so a [NextFire.SunRelative] for today is approximate: its time (from the sun) may already have passed.
     */
    fun next(timers: List<TimerSpec>, clock: Clock): NextFire {
        val active = timers.filter { it.active }
        if (active.isEmpty()) return NextFire.None
        val now = LocalDateTime.now(clock)
        val today = now.toLocalDate()
        for (offset in 0..HORIZON_DAYS) {
            val day = today.plusDays(offset.toLong())
            var best: NextFire.At? = null
            var sun: NextFire.SunRelative? = null
            for (t in active) {
                if (!firesOn(t, day)) continue
                if (TimerTypes.isSun(t.type)) {
                    if (sun == null) sun = NextFire.SunRelative(day, t)
                } else {
                    val time = parseTime(t.time) ?: continue
                    val at = LocalDateTime.of(day, time)
                    if (!at.isAfter(now)) continue
                    if (best == null || at.isBefore(best.time)) best = NextFire.At(at, t)
                }
            }
            if (best != null) return best
            if (sun != null) return sun
        }
        return NextFire.None
    }

    fun summary(timers: List<TimerSpec>, clock: Clock) = TimerSummary(timers.size, timers.count { it.active }, next(timers, clock))

    private fun parseTime(s: String?): LocalTime? = try {
        LocalTime.parse(s?.trim())
    } catch (e: Exception) {
        null
    }

    private fun firesOn(t: TimerSpec, day: LocalDate): Boolean {
        return when (t.type) {
            // the server uses the date of a FIXED timer only, and the parity of the day of the month (not the days mask) for 6 and 7
            TimerTypes.FIXED -> TimerTypes.fixedDate(t.date) == day
            TimerTypes.ODD_DAYS -> day.dayOfMonth % 2 == 1
            TimerTypes.EVEN_DAYS -> day.dayOfMonth % 2 == 0
            TimerTypes.ODD_WEEKS -> TimerTypes.allows(t.days, day.dayOfWeek) && day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) % 2 == 1
            TimerTypes.EVEN_WEEKS -> TimerTypes.allows(t.days, day.dayOfWeek) && day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) % 2 == 0
            TimerTypes.MONTHLY -> day.dayOfMonth == t.mDay
            TimerTypes.MONTHLY_WEEKDAY -> weekdayOccurrence(t, day)
            TimerTypes.YEARLY -> day.monthValue == t.month && day.dayOfMonth == t.mDay
            TimerTypes.YEARLY_WEEKDAY -> day.monthValue == t.month && weekdayOccurrence(t, day)
            else -> TimerTypes.allows(t.days, day.dayOfWeek)
        }
    }

    /** The day is a weekday of the mask and the [TimerSpec.occurrence]th of its month (5 is the last). */
    private fun weekdayOccurrence(t: TimerSpec, day: LocalDate): Boolean {
        if (t.days and (1 shl (day.dayOfWeek.value - 1)) == 0) return false
        return if (t.occurrence == 5) day.plusDays(7).month != day.month else (day.dayOfMonth - 1) / 7 + 1 == t.occurrence
    }
}
