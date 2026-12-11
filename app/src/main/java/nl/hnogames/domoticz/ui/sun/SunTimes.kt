package nl.hnogames.domoticz.ui.sun

/** Sky phase of a stretch of the day, from darkest to brightest. */
enum class Phase { NIGHT, ASTRO, NAUTICAL, CIVIL, DAY }

/** A stretch of the day in minutes. Always inside 0..1440; a stretch across midnight comes as two pieces. */
data class Segment(val startMin: Int, val endMin: Int, val phase: Phase)

/**
 * Sun and twilight times of one day as minutes of the day. Null means missing, not applicable
 * ("00:00" from the server counts as not applicable) or unparsable.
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
    /** Day length in minutes if known; used only to tell polar day from polar night when nothing else is known. */
    val dayLengthMin: Int? = null,
) {
    private data class Event(val min: Int?, val phaseAfter: Phase)

    /** The day covered from 0 to 1440, in order. Out-of-order or missing events are dropped. */
    fun segments(): List<Segment> {
        val ordered = listOf(
            Event(astroStart, Phase.ASTRO),
            Event(nauticalStart, Phase.NAUTICAL),
            Event(civilStart, Phase.CIVIL),
            Event(sunrise, Phase.DAY),
            Event(sunset, Phase.CIVIL),
            Event(civilEnd, Phase.NAUTICAL),
            Event(nauticalEnd, Phase.ASTRO),
            Event(astroEnd, Phase.NIGHT),
        )
        val kept = ArrayList<Event>()
        var last = 0
        for (e in ordered) {
            val m = e.min ?: continue
            if (m <= last || m >= MINUTES_PER_DAY) continue // "00:00", equal or out of order
            kept.add(e)
            last = m
        }
        if (kept.isEmpty()) {
            val phase = if (isPolarDay()) Phase.DAY else Phase.NIGHT
            return listOf(Segment(0, MINUTES_PER_DAY, phase))
        }
        // Outside the first and last event the sky is one step darker than the first phase shown.
        val first = kept.first().phaseAfter
        val outer = if (first == Phase.NIGHT) Phase.NIGHT else Phase.entries[first.ordinal - 1]
        val result = ArrayList<Segment>()
        var start = 0
        var phase = outer
        for (e in kept) {
            if (e.min!! > start) result.add(Segment(start, e.min, phase))
            start = e.min
            phase = e.phaseAfter
        }
        if (start < MINUTES_PER_DAY) result.add(Segment(start, MINUTES_PER_DAY, phase))
        return result
    }

    private fun isPolarDay(): Boolean = (dayLengthMin ?: 0) >= MINUTES_PER_DAY

    companion object {
        const val MINUTES_PER_DAY = 1440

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

        private val TIME = Regex("""(\d{1,2}):(\d{2})""")
    }
}

/** What the sun chip shows. For the night form [text] is only the time; the UI adds "Sunrise %s". */
data class SunChipLabel(val isDay: Boolean, val text: String)

object SunChipText {
    private const val EN_DASH = "–"

    fun of(times: SunTimes, nowMin: Int, is24h: Boolean): SunChipLabel {
        val rise = times.sunrise
        val set = times.sunset
        if (rise == null || set == null || set <= rise) {
            val polarDay = times.segments().singleOrNull()?.phase == Phase.DAY
            return SunChipLabel(polarDay, "")
        }
        val now = Math.floorMod(nowMin, SunTimes.MINUTES_PER_DAY)
        return if (now in rise until set) {
            SunChipLabel(true, "${format(rise, is24h)} $EN_DASH ${format(set, is24h)}")
        } else {
            SunChipLabel(false, format(rise, is24h)) // next sunrise: tomorrow's is taken as today's
        }
    }

    fun format(min: Int, is24h: Boolean): String {
        val m = Math.floorMod(min, SunTimes.MINUTES_PER_DAY)
        val h = m / 60
        val mm = m % 60
        if (is24h) return "%02d:%02d".format(h, mm)
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d %s".format(h12, mm, if (h < 12) "AM" else "PM")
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
