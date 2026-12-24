package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.speech.VoiceText
import nl.hnogames.domoticz.ui.sun.SunTimes
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** Why a check blocks. [unreadable] ones could not be judged: the user is told of those, not of a check that did not match. */
enum class CheckReason(val unreadable: Boolean) {
    OUTSIDE_TIME(false),
    WRONG_DAY(false),
    NOT_NIGHT(false),
    BELOW_MIN(false),
    ABOVE_MAX(false),

    /** The check itself makes no sense (an empty window, no bounds). */
    INVALID(true),
    NO_SUN_TIMES(true),

    /** No reading, or one without a value or a time. */
    NO_READING(true),

    /** The value is not a finite number. */
    BAD_VALUE(true),
    STALE(true),
    FUTURE_READING(true),

    /** The sensor at this idx has another name now. */
    CHANGED(true),
}

data class SensorKey(val idx: Int, val field: String) {
    override fun toString() = "SensorKey"
}

/** [value] of one sensor field in [unit], [at], when the sensor last reported, and the [name] it has now. */
data class SensorReading(val value: Double?, val at: Instant?, val name: String?, val unit: String? = null) {
    override fun toString() = "SensorReading"
}

/** The sun [times] of the server, and its wall clock, which showed [serverTime] at [readAt]. */
data class SunReading(val times: SunTimes, val serverTime: LocalDateTime, val readAt: Instant)

/** What was read for the checks. Null or absent means it could not be read. */
data class CheckFacts(val sun: SunReading? = null, val sensors: Map<SensorKey, SensorReading> = emptyMap()) {
    override fun toString() = "CheckFacts"
}

/** What has to be read before [RoutineChecks.evaluate]. */
data class FactsNeeded(val sun: Boolean, val sensors: List<SensorKey>) {
    val sensorIdx: List<Int> get() = sensors.map { it.idx }.distinct()

    companion object {
        val NOTHING = FactsNeeded(false, emptyList())
    }
}

/** The check at [index] of the list blocks for [reason]. */
data class CheckBlock(val index: Int, val check: RoutineCheck, val reason: CheckReason)

/** [local]: the checks that need nothing from the server block already, so nothing else was looked at. */
data class ChecksResult(val blocks: List<CheckBlock>, val local: Boolean = false) {
    val passed: Boolean get() = blocks.isEmpty()

    /** True when the checks block only because none of the blocking ones could be judged. */
    val unreadable: Boolean get() = blocks.isNotEmpty() && blocks.all { it.reason.unreadable }

    /**
     * Whether the user has to hear that something could not be read, also when another check did not match. When the
     * local checks block, the run would not have happened anyway, so only if nothing else blocks it.
     */
    val tellUnreadable: Boolean get() = if (local) unreadable else blocks.any { it.reason.unreadable }
}

/**
 * Pure decision of the ONLY IF part of a routine. All checks must pass; no checks passes. A check that cannot be judged
 * blocks.
 *
 * - Times are the wall clock of the given zone, to the minute, so a time that daylight saving skips never happens and
 *   one that it repeats matches both times. Sensor ages are real elapsed time.
 * - A time window is start inclusive, end exclusive, and runs past midnight when the start is after the end.
 * - Night runs from sunset to sunrise (the ones of the day of the run, also after midnight), each moved by its offset.
 *   It is judged on the server's wall clock at the time of the run, which is where the sun times come from. Offsets that leave no night never match; offsets that make it a whole day or more are invalid.
 * - Weekdays count the day the run belongs to: yesterday when any time window or night that runs past midnight is in
 *   its part after midnight, else today. A night that matches counts the server's date it began on. With several such
 *   checks one is enough. Every weekday check uses that same day.
 *   When night cannot be read, a weekday check only blocks if none of yesterday, today and tomorrow (the server's date
 *   may be ahead) would do.
 *
 * What needs nothing to be read (windows, weekdays, invalid checks) is judged first: if any of those blocks, nothing
 * else is looked at and only those blocks are reported.
 */
object RoutineChecks {
    /** How far in the future a sensor time may be: the clocks of server and phone differ a little. */
    val FUTURE_TOLERANCE: Duration = Duration.ofMinutes(5)

    private const val DAY = SunTimes.MINUTES_PER_DAY

    private class Moment(val minute: Int, val today: Int, val yesterday: Int, val tomorrow: Int)

    /** [day] is the weekday a matching night began on. */
    private class Night(val reason: CheckReason?, val day: Int? = null, val afterMidnight: Boolean = false)

    fun needed(checks: List<RoutineCheck>, at: Instant, zone: ZoneId): FactsNeeded {
        if (cheapBlocks(checks, moment(at, zone)).isNotEmpty()) return FactsNeeded.NOTHING
        return FactsNeeded(
            checks.any { it is RoutineCheck.Night },
            checks.filterIsInstance<RoutineCheck.SensorRange>().map { SensorKey(it.idx, it.field) }.distinct(),
        )
    }

    fun evaluate(checks: List<RoutineCheck>, at: Instant, zone: ZoneId, facts: CheckFacts, locale: Locale): ChecksResult {
        val now = moment(at, zone)
        val cheap = cheapBlocks(checks, now)
        if (cheap.isNotEmpty()) return ChecksResult(cheap, local = true)

        val blocks = ArrayList<CheckBlock>()
        val window = windowAfterMidnight(checks, now)
        var nightDay: Int? = null
        var nightUnknown = false
        checks.forEachIndexed { i, check ->
            val reason = when (check) {
                is RoutineCheck.Night -> night(check, at, facts.sun).let {
                    if (it.day != null && (nightDay == null || it.afterMidnight)) nightDay = it.day
                    if (it.reason?.unreadable == true) nightUnknown = true
                    it.reason
                }
                is RoutineCheck.SensorRange -> sensor(check, at, facts.sensors[SensorKey(check.idx, check.field)], locale)
                is RoutineCheck.TimeWindow, is RoutineCheck.Weekdays -> null
            }
            if (reason != null) blocks += CheckBlock(i, check, reason)
        }
        val days = when {
            window -> listOf(now.yesterday)
            nightDay != null -> listOfNotNull(nightDay)
            nightUnknown -> listOf(now.today, now.yesterday, now.tomorrow)
            else -> listOf(now.today)
        }
        blocks += dayBlocks(checks, days)
        return ChecksResult(blocks.sortedBy { it.index })
    }

    private fun moment(at: Instant, zone: ZoneId): Moment {
        val local = at.atZone(zone).toLocalDateTime()
        return Moment(
            local.hour * 60 + local.minute,
            local.dayOfWeek.value,
            local.toLocalDate().minusDays(1).dayOfWeek.value,
            local.toLocalDate().plusDays(1).dayOfWeek.value,
        )
    }

    private fun cheapBlocks(checks: List<RoutineCheck>, now: Moment): List<CheckBlock> {
        // whether a night has passed midnight, and which date the server has, is only known with the server's answer
        val days = when {
            windowAfterMidnight(checks, now) -> listOf(now.yesterday)
            checks.any { it is RoutineCheck.Night && valid(it) } -> listOf(now.today, now.yesterday, now.tomorrow)
            else -> listOf(now.today)
        }
        val blocks = ArrayList<CheckBlock>()
        checks.forEachIndexed { i, check ->
            val reason = when {
                !valid(check) -> CheckReason.INVALID
                check is RoutineCheck.TimeWindow && !inside(now.minute, check.startMinute, check.endMinute) -> CheckReason.OUTSIDE_TIME
                else -> null
            }
            if (reason != null) blocks += CheckBlock(i, check, reason)
        }
        blocks += dayBlocks(checks, days)
        return blocks.sortedBy { it.index }
    }

    private fun dayBlocks(checks: List<RoutineCheck>, days: List<Int>): List<CheckBlock> = checks.mapIndexedNotNull { i, c ->
        if (c is RoutineCheck.Weekdays && valid(c) && days.none { it in c.days }) CheckBlock(i, c, CheckReason.WRONG_DAY) else null
    }

    private fun valid(check: RoutineCheck): Boolean = when (check) {
        is RoutineCheck.TimeWindow ->
            check.startMinute in 0 until DAY && check.endMinute in 0 until DAY && check.startMinute != check.endMinute
        is RoutineCheck.Weekdays -> check.days.isNotEmpty() && check.days.all { it in 1..7 }
        is RoutineCheck.Night -> check.sunsetOffsetMin in -DAY..DAY && check.sunriseOffsetMin in -DAY..DAY
        is RoutineCheck.SensorRange -> {
            val bounds = listOfNotNull(check.min, check.max)
            bounds.isNotEmpty() && bounds.all { it.isFinite() } && check.maxAgeSeconds > 0 &&
                (check.min == null || check.max == null || check.min <= check.max)
        }
    }

    private fun inside(minute: Int, start: Int, end: Int): Boolean =
        if (start < end) minute >= start && minute < end else minute >= start || minute < end

    private fun windowAfterMidnight(checks: List<RoutineCheck>, now: Moment): Boolean = checks.any {
        it is RoutineCheck.TimeWindow && valid(it) && it.startMinute > it.endMinute && now.minute < it.endMinute
    }

    private fun night(check: RoutineCheck.Night, at: Instant, sun: SunReading?): Night {
        // the sunrise and sunset the app shows: inconsistent ones count as missing
        val rise = sun?.times?.keptSunrise()
        val set = sun?.times?.keptSunset()
        if (sun == null || rise == null || set == null || rise == set) return Night(CheckReason.NO_SUN_TIMES)
        val length = Math.floorMod(rise - set, DAY) - check.sunsetOffsetMin + check.sunriseOffsetMin
        if (length <= 0) return Night(CheckReason.NOT_NIGHT)
        if (length >= DAY) return Night(CheckReason.INVALID)
        val start = Math.floorMod(set + check.sunsetOffsetMin, DAY)
        val end = Math.floorMod(rise + check.sunriseOffsetMin, DAY)
        // the server's clock at [at], which may be before the answer was read
        val local = sun.serverTime.minus(Duration.between(at, sun.readAt))
        val minute = local.hour * 60 + local.minute
        if (!inside(minute, start, end)) return Night(CheckReason.NOT_NIGHT)
        val afterMidnight = start > end && minute < end
        val began = if (afterMidnight) local.toLocalDate().minusDays(1) else local.toLocalDate()
        return Night(null, began.dayOfWeek.value, afterMidnight)
    }

    /**
     * Whether a stored name still names what the server calls [current]. [VoiceText.fold] leaves nothing of a blank or
     * emoji-only name, so such a name has to be the same text.
     */
    internal fun sameName(current: String?, stored: String?, locale: Locale): Boolean {
        val a = VoiceText.fold(current, locale)
        val b = VoiceText.fold(stored, locale)
        return if (a.isEmpty() || b.isEmpty()) current != null && current.trim() == stored?.trim() else a == b
    }

    private fun sensor(check: RoutineCheck.SensorRange, at: Instant, reading: SensorReading?, locale: Locale): CheckReason? {
        if (reading == null) return CheckReason.NO_READING
        // an idx can be reused: judged before the value, which may belong to another sensor
        if (!sameName(reading.name, check.name, locale)) return CheckReason.CHANGED
        val value = reading.value ?: return CheckReason.NO_READING
        val time = reading.at ?: return CheckReason.NO_READING
        return when {
            !value.isFinite() -> CheckReason.BAD_VALUE
            time.isAfter(at.plus(FUTURE_TOLERANCE)) -> CheckReason.FUTURE_READING
            Duration.between(time, at) > Duration.ofSeconds(check.maxAgeSeconds.toLong()) -> CheckReason.STALE
            check.min != null && value < check.min -> CheckReason.BELOW_MIN
            check.max != null && value > check.max -> CheckReason.ABOVE_MAX
            else -> null
        }
    }
}
