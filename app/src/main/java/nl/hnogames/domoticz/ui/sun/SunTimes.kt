package nl.hnogames.domoticz.ui.sun

import java.util.Locale

/** Sky phase of a stretch of the day, from darkest to brightest. */
enum class Phase { NIGHT, ASTRO, NAUTICAL, CIVIL, DAY }

/** A stretch of the day in minutes. Always inside 0..1440; a stretch across midnight comes as two pieces. */
data class Segment(val startMin: Int, val endMin: Int, val phase: Phase)

/**
 * Sun and twilight times of one day as minutes of the day. Null means missing, not applicable
 * or unparsable. The server sends "00:00" for an event that does not happen that day; [parseEvent]
 * and [parse] turn it into null, so a real event at exactly midnight cannot be represented.
 *
 * Morning events are [astroStart], [nauticalStart], [civilStart] and [sunrise]; evening events are
 * [sunset], [civilEnd], [nauticalEnd] and [astroEnd]. An evening event that is earlier on the clock
 * than the morning events (a sunset at 00:30, a twilight end at 01:10 in high-latitude summer)
 * belongs to the next day and is wrapped around midnight.
 */
data class SunTimes(
    val astroStart: Int? = null,
    val nauticalStart: Int? = null,
    val civilStart: Int? = null,
    val sunrise: Int? = null,
    val sunset: Int? = null,
    val civilEnd: Int? = null,
    val nauticalEnd: Int? = null,
    val astroEnd: Int? = null,
    /**
     * Day length in minutes if known; used only to tell polar day from polar night when nothing
     * else is known. A value of [POLAR_DAY_MIN] (23:59) or more counts as polar day; this assumes
     * the server rounds a sun that never sets to 23:59 or 24:00.
     */
    val dayLengthMin: Int? = null,
) {
    private class Event(val min: Int?, val phaseAfter: Phase, val morning: Boolean, val isSunrise: Boolean = false)

    private val ordered = listOf(
        Event(astroStart, Phase.ASTRO, true),
        Event(nauticalStart, Phase.NAUTICAL, true),
        Event(civilStart, Phase.CIVIL, true),
        Event(sunrise, Phase.DAY, true, isSunrise = true),
        Event(sunset, Phase.CIVIL, false),
        Event(civilEnd, Phase.NAUTICAL, false),
        Event(nauticalEnd, Phase.ASTRO, false),
        Event(astroEnd, Phase.NIGHT, false),
    )

    private fun valid(e: Event): Int? = e.min?.takeIf { it in 1 until MINUTES_PER_DAY }

    /**
     * Evening events on a continuous clock, where 1440 or more is after midnight: a value lower
     * than the one before it (or, with morning events, one at or before the last morning event) is
     * the next day's. A wrapped event must land before the first morning event, or without morning
     * events before the first evening event; later ones are dropped.
     */
    private fun evening(lastMorning: Int, firstMorning: Int?): List<Pair<Event, Int>> {
        val unwrapped = HashMap<Event, Int>()
        var day = 0
        var prev: Int? = null
        var firstRaw: Int? = null
        for (e in ordered) {
            if (e.morning) continue
            val raw = valid(e) ?: continue
            if (prev == null) {
                firstRaw = raw
                if (lastMorning > 0 && raw <= lastMorning) day = 1
            } else if (raw < prev) day++
            prev = raw
            if (day > 1) continue
            val bound = firstMorning ?: firstRaw!!
            if (day == 1 && raw >= bound) continue
            unwrapped[e] = raw + day * MINUTES_PER_DAY
        }
        return increasing(ordered.filter { !it.morning }, lowerBound = lastMorning) { unwrapped[it] }
    }

    /** The kept events with their minute on a continuous clock (1440 and up is after midnight). */
    private fun keptEvents(): List<Pair<Event, Int>> {
        val morning = increasing(ordered.filter { it.morning }) { valid(it) }
        // Plan B: keep the longest morning run, evening events must fit around it.
        val eveningB = evening(morning.lastOrNull()?.second ?: 0, morning.firstOrNull()?.second)
        val planB = morning + eveningB
        // Plan A: keep the evening as it reads on its own, morning values must come before it.
        val evening0 = evening(0, null)
        val limit = evening0.firstOrNull()?.second?.takeIf { it < MINUTES_PER_DAY }
        if (limit == null || morning.lastOrNull()?.second?.let { it < limit } != false) return planB
        val morningA = increasing(ordered.filter { it.morning }) { valid(it)?.takeIf { v -> v < limit } }
        val planA = morningA + evening(morningA.lastOrNull()?.second ?: 0, morningA.firstOrNull()?.second)
        // The plan that keeps more events wins; a tie keeps the longest morning run.
        return if (planA.size > planB.size) planA else planB
    }

    /** Sunrise minute of the day if the sunrise event is kept, else null. */
    internal fun keptSunrise(): Int? =
        keptEvents().firstOrNull { it.first === ordered[3] }?.let { it.second % MINUTES_PER_DAY }

    /** Sunset minute of the day (may be before sunrise on the clock) if the sunset event is kept, else null. */
    internal fun keptSunset(): Int? =
        keptEvents().firstOrNull { it.first === ordered[4] }?.let { it.second % MINUTES_PER_DAY }

    /**
     * The day covered from 0 to 1440, in order. Missing events and events that contradict the
     * others are dropped one by one; the rest are kept. Evening events past midnight are wrapped
     * to the start of the day, so segments still cover 0..1440.
     *
     * Rules for dropping: morning events and evening events are each reduced to their longest
     * increasing run. An evening value that drops below the one before it, or (with morning
     * events) is at or before the last morning event, is tomorrow's and is wrapped; after
     * wrapping it is dropped if it is not before the first morning event (or, without morning
     * events, before the first evening event), because it would overlap the start of the day.
     * If the morning run reaches the evening events (one bad late morning value), the plan that
     * keeps more events in total wins: either that morning run with the evening fitted around it,
     * or the evening as it reads alone with only the morning values before it.
     *
     * The phase before the first kept event is the phase after the event that precedes it in the
     * full ordered list, even if that one was dropped (NIGHT if there is none). With wrapped
     * events that is the phase before the first wrapped event, which is the phase at minute 0.
     * Exceptions: if no morning twilight survived before sunrise, or no evening twilight survived
     * after sunset, the sky around sunrise and sunset is NIGHT rather than a twilight we know
     * nothing about. These two are a deliberate simplification, not an exact model of the sky.
     */
    fun segments(): List<Segment> {
        val kept = keptEvents()
        if (kept.isEmpty()) {
            val phase = if (isPolarDay()) Phase.DAY else Phase.NIGHT
            return listOf(Segment(0, MINUTES_PER_DAY, phase))
        }
        val eveningTwilight = kept.any { !it.first.morning && it.first !== ordered[4] }
        fun phaseAfter(e: Event) =
            if (e === ordered[4] && !eveningTwilight) Phase.NIGHT else e.phaseAfter

        val wrapped = kept.filter { it.second >= MINUTES_PER_DAY }
        val direct = kept.filter { it.second < MINUTES_PER_DAY }
        fun before(e: Event): Phase {
            if (e.isSunrise) return Phase.NIGHT
            val idx = ordered.indexOf(e)
            return if (idx == 0) Phase.NIGHT else ordered[idx - 1].phaseAfter
        }
        // Clock order: wrapped events (earliest in the day) first, then the rest. Minute 0 has the
        // phase before the first of them.
        val clock = wrapped + direct
        var phase = before(clock.first().first)
        val result = ArrayList<Segment>()
        var start = 0
        for ((e, u) in clock) {
            val m = u % MINUTES_PER_DAY
            if (m > start) result.add(Segment(start, m, phase))
            start = m
            phase = phaseAfter(e)
        }
        if (start < MINUTES_PER_DAY) result.add(Segment(start, MINUTES_PER_DAY, phase))
        return result
    }

    /**
     * Longest strictly increasing run of [value]s above [lowerBound], in list order; only the
     * inconsistent values are dropped. Of equal neighbours the later event is kept.
     */
    private fun increasing(
        events: List<Event>, lowerBound: Int = 0, value: (Event) -> Int?,
    ): List<Pair<Event, Int>> {
        val all = events.mapNotNull { e -> value(e)?.takeIf { it > lowerBound }?.let { e to it } }
        // Of equal neighbours the later event wins: the earlier one lasts zero minutes.
        val items = all.filterIndexed { i, p -> all.getOrNull(i + 1)?.second != p.second }
        val best = IntArray(items.size) { 1 }
        val prev = IntArray(items.size) { -1 }
        for (i in items.indices) for (j in 0 until i) {
            if (items[j].second < items[i].second && best[j] + 1 > best[i]) {
                best[i] = best[j] + 1
                prev[i] = j
            }
        }
        var end = -1
        for (i in items.indices) if (end < 0 || best[i] > best[end]) end = i
        val out = ArrayList<Pair<Event, Int>>()
        var i = end
        while (i >= 0) { out.add(0, items[i]); i = prev[i] }
        return out
    }

    private fun isPolarDay(): Boolean = (dayLengthMin ?: 0) >= POLAR_DAY_MIN

    companion object {
        const val MINUTES_PER_DAY = 1440

        /** Day length from which the sun counts as never setting (23:59, to allow for rounding). */
        const val POLAR_DAY_MIN = MINUTES_PER_DAY - 1

        /** "HH:mm" (or "HH:mm:ss", or a date followed by a time) to minutes of the day; null if unusable. */
        fun parseMinutes(text: String?): Int? {
            if (text.isNullOrBlank()) return null
            val m = TIME.find(text.trim()) ?: return null
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (h !in 0..23 || min !in 0..59) return null
            return h * 60 + min
        }

        /** Like [parseMinutes] but "00:00" means the event does not happen and gives null. */
        fun parseEvent(text: String?): Int? = parseMinutes(text)?.takeIf { it != 0 }

        /** Day length "HH:mm" to minutes; "24:00" is allowed. */
        fun parseDayLength(text: String?): Int? {
            if (text.isNullOrBlank()) return null
            val m = TIME.find(text.trim()) ?: return null
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (min !in 0..59 || h > 24) return null
            return h * 60 + min
        }

        fun parse(
            astroStart: String?, nauticalStart: String?, civilStart: String?,
            sunrise: String?, sunset: String?,
            civilEnd: String?, nauticalEnd: String?, astroEnd: String?,
            dayLength: String? = null,
        ) = SunTimes(
            parseEvent(astroStart), parseEvent(nauticalStart), parseEvent(civilStart),
            parseEvent(sunrise), parseEvent(sunset),
            parseEvent(civilEnd), parseEvent(nauticalEnd), parseEvent(astroEnd),
            parseDayLength(dayLength),
        )

        /**
         * Minute of the day now, from the server time at fetch plus the time elapsed since the fetch.
         * Wraps around midnight.
         */
        fun nowMinutes(serverTimeMin: Int, elapsedMs: Long): Int {
            val elapsedMin = Math.floorDiv(elapsedMs.coerceAtLeast(0L), 60_000L)
            return Math.floorMod(serverTimeMin + elapsedMin, MINUTES_PER_DAY.toLong()).toInt()
        }

        private val TIME = Regex("""(?<!\d)(\d{1,2}):(\d{2})(?!\d)""")
    }
}

/** What the sun chip shows. For the night form [text] is only the time; the UI adds "Sunrise %s". */
data class SunChipLabel(val isDay: Boolean, val text: String)

object SunChipText {
    private const val EN_DASH = "–"

    /**
     * Chip text for [nowMin]. [formatTime] turns a minute of the day into text; pass a localized
     * one from the UI, or [formatter] for plain 24h/12h. The 12h form of [formatter] hard-codes
     * "AM"/"PM", so the UI should pass a localized formatter instead.
     *
     * Sunrise and sunset are the ones kept by [SunTimes.segments] (one source of truth with the
     * band): a sunrise or sunset that was dropped as inconsistent counts as missing.
     *
     * Day: "rise – set", night: just the next sunrise. Sunset may be past midnight (sunset
     * before sunrise on the clock); day then runs from sunrise through midnight to sunset.
     * Fallback when sunrise or sunset is null (or both are equal): [SunChipLabel.isDay] comes
     * from the band phase at [nowMin], and the text is the sunrise time at night when sunrise is
     * known, otherwise empty (also for polar day and night).
     */
    fun of(times: SunTimes, nowMin: Int, formatTime: (Int) -> String): SunChipLabel {
        val rise = times.keptSunrise()
        val set = times.keptSunset()
        val now = Math.floorMod(nowMin, SunTimes.MINUTES_PER_DAY)
        if (rise == null || set == null || rise == set) {
            val isDay = times.segments().firstOrNull { now >= it.startMin && now < it.endMin }?.phase == Phase.DAY
            return SunChipLabel(isDay, if (!isDay && rise != null) formatTime(rise) else "")
        }
        val isDay = if (set > rise) now in rise until set else now >= rise || now < set
        return if (isDay) {
            SunChipLabel(true, "${formatTime(rise)} $EN_DASH ${formatTime(set)}")
        } else {
            SunChipLabel(false, formatTime(rise)) // next sunrise: tomorrow's is taken as today's
        }
    }

    /** Plain 24h or 12h formatter, independent of the JVM locale. */
    fun formatter(is24h: Boolean): (Int) -> String = { format(it, is24h) }

    fun format(min: Int, is24h: Boolean): String {
        val m = Math.floorMod(min, SunTimes.MINUTES_PER_DAY)
        val h = m / 60
        val mm = m % 60
        if (is24h) return String.format(Locale.ROOT, "%02d:%02d", h, mm)
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format(Locale.ROOT, "%d:%02d %s", h12, mm, if (h < 12) "AM" else "PM")
    }
}

/** Colours for the 24h band, as ARGB ints, interpolated between a day and a night colour. */
object SunBandColors {
    const val CIVIL_FRACTION = 0.25f
    const val NAUTICAL_FRACTION = 0.5f
    const val ASTRO_FRACTION = 0.75f

    fun forPhase(phase: Phase, day: Int, night: Int): Int = when (phase) {
        Phase.DAY -> day
        Phase.CIVIL -> mix(day, night, CIVIL_FRACTION)
        Phase.NAUTICAL -> mix(day, night, NAUTICAL_FRACTION)
        Phase.ASTRO -> mix(day, night, ASTRO_FRACTION)
        Phase.NIGHT -> night
    }

    /** Per-channel linear mix; 0 gives [from], 1 gives [to]. */
    fun mix(from: Int, to: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        fun ch(shift: Int): Int {
            val a = (from ushr shift) and 0xFF
            val b = (to ushr shift) and 0xFF
            return Math.round(a + (b - a) * f)
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
