package nl.hnogames.domoticz.ui.sun

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SunTimesTest {
    private fun m(s: String) = SunTimes.parseMinutes(s)!!

    private val normal = SunTimes.parse(
        "04:00", "05:00", "06:00", "07:00", "19:00", "20:00", "21:00", "22:00", "12:00",
    )

    @Test
    fun parsesTimes() {
        assertEquals(8 * 60 + 12, SunTimes.parseMinutes("08:12"))
        assertEquals(23 * 60 + 59, SunTimes.parseMinutes("23:59"))
        assertEquals(12 * 60 + 34, SunTimes.parseMinutes("2024-05-01 12:34:56"))
        assertEquals(0, SunTimes.parseMinutes("00:00"))
    }

    @Test
    fun parseRejectsBadInput() {
        assertNull(SunTimes.parseMinutes(null))
        assertNull(SunTimes.parseMinutes(""))
        assertNull(SunTimes.parseMinutes("abc"))
        assertNull(SunTimes.parseMinutes("25:00"))
        assertNull(SunTimes.parseMinutes("12:75"))
    }

    @Test
    fun zeroEventIsNotApplicable() {
        assertNull(SunTimes.parseEvent("00:00"))
        assertEquals(60, SunTimes.parseEvent("01:00"))
    }

    @Test
    fun segmentsAreOrderedAndCoverTheDay() {
        val s = normal.segments()
        assertEquals(
            listOf(Phase.NIGHT, Phase.ASTRO, Phase.NAUTICAL, Phase.CIVIL, Phase.DAY,
                Phase.CIVIL, Phase.NAUTICAL, Phase.ASTRO, Phase.NIGHT),
            s.map { it.phase },
        )
        assertEquals(0, s.first().startMin)
        assertEquals(1440, s.last().endMin)
        for (i in 1 until s.size) assertEquals(s[i - 1].endMin, s[i].startMin)
        assertEquals(Segment(7 * 60, 19 * 60, Phase.DAY), s[4])
    }

    @Test
    fun nightCrossingMidnightIsSplitInTwoPieces() {
        val s = normal.segments()
        assertEquals(Segment(0, 4 * 60, Phase.NIGHT), s.first())
        assertEquals(Segment(22 * 60, 1440, Phase.NIGHT), s.last())
    }

    @Test
    fun missingValuesDropTheirSegment() {
        val t = SunTimes.parse(null, "05:00", "06:00", "07:00", "19:00", "20:00", "21:00", null)
        val phases = t.segments().map { it.phase }
        assertEquals(
            listOf(Phase.ASTRO, Phase.NAUTICAL, Phase.CIVIL, Phase.DAY, Phase.CIVIL, Phase.NAUTICAL, Phase.ASTRO),
            phases,
        )
        assertEquals(1440, t.segments().last().endMin)
    }

    @Test
    fun zeroZeroAndEqualValuesAreDropped() {
        val zero = SunTimes.parse("00:00", "05:00", "06:00", "07:00", "19:00", "20:00", "21:00", "00:00")
        assertEquals(zero.segments(), SunTimes.parse(null, "05:00", "06:00", "07:00", "19:00", "20:00", "21:00", null).segments())
        val equal = SunTimes.parse("05:00", "05:00", "06:00", "07:00", "19:00", "20:00", "21:00", "21:00")
        val s = equal.segments()
        assertEquals(s.map { it.startMin }.distinct(), s.map { it.startMin })
        assertEquals(1440, s.last().endMin)
        assertEquals(
            listOf(
                Segment(0, 5 * 60, Phase.ASTRO), Segment(5 * 60, 6 * 60, Phase.NAUTICAL),
                Segment(6 * 60, 7 * 60, Phase.CIVIL), Segment(7 * 60, 19 * 60, Phase.DAY),
                Segment(19 * 60, 20 * 60, Phase.CIVIL), Segment(20 * 60, 21 * 60, Phase.NAUTICAL),
                Segment(21 * 60, 1440, Phase.NIGHT),
            ),
            s,
        )
        for (x in s) assertEquals(true, x.endMin > x.startMin)
    }

    @Test
    fun outOfOrderValuesAreDropped() {
        val t = SunTimes.parse("04:00", "03:00", "06:00", "07:00", "19:00", "20:00", "21:00", "22:00")
        val s = t.segments()
        for (i in 1 until s.size) assertEquals(s[i - 1].endMin, s[i].startMin)
        assertEquals(false, s.any { it.phase == Phase.NAUTICAL && it.endMin <= 6 * 60 })
        assertEquals(Segment(4 * 60, 6 * 60, Phase.ASTRO), s[1])
    }

    @Test
    fun polarDay() {
        val t = SunTimes.parse(null, null, null, null, null, null, null, null, "24:00")
        assertEquals(listOf(Segment(0, 1440, Phase.DAY)), t.segments())
    }

    @Test
    fun polarNight() {
        val t = SunTimes.parse("00:00", "00:00", "00:00", "00:00", "00:00", "00:00", "00:00", "00:00", "00:00")
        assertEquals(listOf(Segment(0, 1440, Phase.NIGHT)), t.segments())
        assertEquals(listOf(Segment(0, 1440, Phase.NIGHT)), SunTimes().segments())
    }

    @Test
    fun polarSummerWithoutAstronomicalNight() {
        val t = SunTimes.parse("00:00", "02:00", "03:00", "04:00", "22:00", "23:00", "23:30", "00:00")
        val s = t.segments()
        assertEquals(Phase.ASTRO, s.first().phase) // never darker than the first listed twilight
        assertEquals(Phase.DAY, s[3].phase)
        assertEquals(0, s.first().startMin)
        assertEquals(1440, s.last().endMin)
    }

    @Test
    fun nowMinutesAddsElapsedTime() {
        assertEquals(m("12:05"), SunTimes.nowMinutes(m("12:00"), 5 * 60_000L + 30_000))
        assertEquals(m("12:00"), SunTimes.nowMinutes(m("12:00"), 59_999L))
        assertEquals(m("00:10"), SunTimes.nowMinutes(m("23:50"), 20 * 60_000L))
        assertEquals(m("12:00"), SunTimes.nowMinutes(m("12:00"), -5_000L))
        assertEquals(m("12:00"), SunTimes.nowMinutes(m("12:00"), 24 * 60 * 60_000L))
    }

    @Test
    fun nowMinutesHugeAndNegative() {
        val big = SunTimes.nowMinutes(100, Long.MAX_VALUE)
        assertTrue(big in 0 until 1440)
        assertEquals(100, SunTimes.nowMinutes(100, Long.MIN_VALUE))
        assertEquals(m("00:10"), SunTimes.nowMinutes(-1430, 0))
        assertEquals(1439, SunTimes.nowMinutes(-1, 0))
    }

    @Test
    fun parseDayLength() {
        assertEquals(12 * 60, SunTimes.parseDayLength("12:00"))
        assertEquals(1440, SunTimes.parseDayLength("24:00"))
        assertEquals(0, SunTimes.parseDayLength("00:00"))
        assertNull(SunTimes.parseDayLength("25:00"))
        assertNull(SunTimes.parseDayLength("12:60"))
        assertNull(SunTimes.parseDayLength(null))
        assertNull(SunTimes.parseDayLength("x"))
        assertNull(SunTimes.parseDayLength("124:00"))
    }

    @Test
    fun timeIsAnchored() {
        assertNull(SunTimes.parseMinutes("123:45"))
        assertNull(SunTimes.parseMinutes("12:345"))
    }

    @Test
    fun polarDayFromDayLength2359() {
        assertEquals(listOf(Segment(0, 1440, Phase.DAY)), SunTimes(dayLengthMin = 1439).segments())
        assertEquals(listOf(Segment(0, 1440, Phase.NIGHT)), SunTimes(dayLengthMin = 1438).segments())
    }

    @Test
    fun sunsetPastMidnightWrapsToDayStart() {
        val s = SunTimes.parse(null, null, null, "05:00", "00:30", null, null, null).segments()
        assertEquals(
            listOf(Segment(0, 30, Phase.DAY), Segment(30, 300, Phase.NIGHT), Segment(300, 1440, Phase.DAY)),
            s,
        )
    }

    @Test
    fun twilightEndPastMidnight() {
        val s = SunTimes.parse("02:00", "03:00", "04:00", "05:00", "23:00", "23:40", "00:20", "01:10").segments()
        assertEquals(
            listOf(
                Segment(0, 20, Phase.NAUTICAL), Segment(20, 70, Phase.ASTRO), Segment(70, 120, Phase.NIGHT),
                Segment(120, 180, Phase.ASTRO), Segment(180, 240, Phase.NAUTICAL), Segment(240, 300, Phase.CIVIL),
                Segment(300, 23 * 60, Phase.DAY), Segment(23 * 60, 23 * 60 + 40, Phase.CIVIL),
                Segment(23 * 60 + 40, 1440, Phase.NAUTICAL),
            ),
            s,
        )
    }

    @Test
    fun oneBadEarlyValueDoesNotWipeLaterEvents() {
        val s = SunTimes.parse("23:00", "05:00", "06:00", "07:00", "19:00", "20:00", "21:00", "22:00").segments()
        assertEquals(Segment(7 * 60, 19 * 60, Phase.DAY), s.first { it.phase == Phase.DAY })
        assertEquals(Segment(22 * 60, 1440, Phase.NIGHT), s.last())
    }

    @Test
    fun sunriseAndSunsetOnly() {
        val s = SunTimes.parse(null, null, null, "07:00", "19:00", null, null, null).segments()
        assertEquals(
            listOf(Segment(0, 420, Phase.NIGHT), Segment(420, 1140, Phase.DAY), Segment(1140, 1440, Phase.NIGHT)),
            s,
        )
    }

    @Test
    fun droppedSunriseKeepsDayBeforeSunset() {
        val s = SunTimes.parse(null, null, null, "00:00", "23:59", null, null, null).segments()
        assertEquals(listOf(Segment(0, 1439, Phase.DAY), Segment(1439, 1440, Phase.NIGHT)), s)
    }
}
