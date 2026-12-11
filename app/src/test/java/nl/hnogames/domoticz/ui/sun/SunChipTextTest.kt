package nl.hnogames.domoticz.ui.sun

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SunChipTextTest {
    private val t = SunTimes.parse("04:00", "05:00", "06:00", "08:12", "17:03", "18:00", "19:00", "20:00")

    @Test
    fun dayForm24h() {
        val l = SunChipText.of(t, 12 * 60, SunChipText.formatter(true))
        assertEquals(SunChipLabel(true, "08:12 – 17:03"), l)
    }

    @Test
    fun dayForm12h() {
        assertEquals(SunChipLabel(true, "8:12 AM – 5:03 PM"), SunChipText.of(t, 12 * 60, SunChipText.formatter(false)))
    }

    @Test
    fun beforeSunriseIsNightWithNextSunrise() {
        assertEquals(SunChipLabel(false, "08:12"), SunChipText.of(t, 5 * 60, SunChipText.formatter(true)))
        assertEquals(SunChipLabel(false, "8:12 AM"), SunChipText.of(t, 0, SunChipText.formatter(false)))
    }

    @Test
    fun afterSunsetIsNightWithNextSunrise() {
        assertEquals(SunChipLabel(false, "08:12"), SunChipText.of(t, 17 * 60 + 3, SunChipText.formatter(true)))
        assertEquals(SunChipLabel(false, "08:12"), SunChipText.of(t, 23 * 60 + 59, SunChipText.formatter(true)))
    }

    @Test
    fun sunriseMinuteIsDayAndSunsetMinuteIsNight() {
        assertEquals(true, SunChipText.of(t, 8 * 60 + 12, SunChipText.formatter(true)).isDay)
        assertEquals(false, SunChipText.of(t, 17 * 60 + 3, SunChipText.formatter(true)).isDay)
    }

    @Test
    fun twelveHourEdges() {
        assertEquals("12:00 AM", SunChipText.format(0, false))
        assertEquals("12:30 PM", SunChipText.format(12 * 60 + 30, false))
        assertEquals("1:05 PM", SunChipText.format(13 * 60 + 5, false))
        assertEquals("00:00", SunChipText.format(0, true))
    }

    @Test
    fun usesElapsedTimeFromServer() {
        val now = SunTimes.nowMinutes(17 * 60, 10 * 60_000L)
        assertEquals(false, SunChipText.of(t, now, SunChipText.formatter(true)).isDay)
    }

    @Test
    fun polarDayAndNightHaveNoTimes() {
        assertEquals(SunChipLabel(true, ""), SunChipText.of(SunTimes(dayLengthMin = 1440), 600, SunChipText.formatter(true)))
        assertEquals(SunChipLabel(false, ""), SunChipText.of(SunTimes(), 600, SunChipText.formatter(true)))
    }

    private val fmt = SunChipText.formatter(true)

    @Test
    fun sunsetPastMidnight() {
        val x = SunTimes.parse("02:00", "03:00", "04:00", "05:00", "00:30", "01:10", null, null)
        val day = SunChipText.of(x, 12 * 60, fmt)
        assertTrue(day.isDay)
        assertEquals("05:00 – 00:30", day.text)
        assertTrue(SunChipText.of(x, 23 * 60 + 50, fmt).isDay)
        assertTrue(SunChipText.of(x, 20, fmt).isDay)
        val night = SunChipText.of(x, 2 * 60, fmt)
        assertFalse(night.isDay)
        assertEquals("05:00", night.text)
    }

    @Test
    fun nullSunriseOrSunsetFallsBackToBandPhase() {
        val onlyRise = SunTimes(sunrise = 8 * 60)
        assertEquals(SunChipLabel(false, "08:00"), SunChipText.of(onlyRise, 6 * 60, fmt))
        assertEquals(SunChipLabel(true, ""), SunChipText.of(onlyRise, 12 * 60, fmt))
        val onlySet = SunTimes(sunset = 20 * 60)
        assertEquals(SunChipLabel(true, ""), SunChipText.of(onlySet, 12 * 60, fmt))
        assertEquals(SunChipLabel(false, ""), SunChipText.of(onlySet, 22 * 60, fmt))
    }

    @Test
    fun customFormatterIsUsed() {
        val l = SunChipText.of(t, 12 * 60, { "<$it>" })
        assertEquals("<492> – <1023>", l.text)
    }
}
