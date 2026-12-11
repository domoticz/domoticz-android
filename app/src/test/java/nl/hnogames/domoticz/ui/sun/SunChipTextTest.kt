package nl.hnogames.domoticz.ui.sun

import org.junit.Assert.assertEquals
import org.junit.Test

class SunChipTextTest {
    private val t = SunTimes.parse("04:00", "05:00", "06:00", "08:12", "17:03", "18:00", "19:00", "20:00")

    @Test
    fun dayForm24h() {
        val l = SunChipText.of(t, 12 * 60, true)
        assertEquals(SunChipLabel(true, "08:12 – 17:03"), l)
    }

    @Test
    fun dayForm12h() {
        assertEquals(SunChipLabel(true, "8:12 AM – 5:03 PM"), SunChipText.of(t, 12 * 60, false))
    }

    @Test
    fun beforeSunriseIsNightWithNextSunrise() {
        assertEquals(SunChipLabel(false, "08:12"), SunChipText.of(t, 5 * 60, true))
        assertEquals(SunChipLabel(false, "8:12 AM"), SunChipText.of(t, 0, false))
    }

    @Test
    fun afterSunsetIsNightWithNextSunrise() {
        assertEquals(SunChipLabel(false, "08:12"), SunChipText.of(t, 17 * 60 + 3, true))
        assertEquals(SunChipLabel(false, "08:12"), SunChipText.of(t, 23 * 60 + 59, true))
    }

    @Test
    fun sunriseMinuteIsDayAndSunsetMinuteIsNight() {
        assertEquals(true, SunChipText.of(t, 8 * 60 + 12, true).isDay)
        assertEquals(false, SunChipText.of(t, 17 * 60 + 3, true).isDay)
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
        assertEquals(false, SunChipText.of(t, now, true).isDay)
    }

    @Test
    fun polarDayAndNightHaveNoTimes() {
        assertEquals(SunChipLabel(true, ""), SunChipText.of(SunTimes(dayLengthMin = 1440), 600, true))
        assertEquals(SunChipLabel(false, ""), SunChipText.of(SunTimes(), 600, true))
    }
}
