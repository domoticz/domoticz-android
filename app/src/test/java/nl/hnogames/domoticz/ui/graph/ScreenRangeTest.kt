package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenRangeTest {
    @Test
    fun hourFetchesDay() {
        assertEquals(GraphRange.DAY, ScreenRange.HOUR.fetchRange)
        assertEquals(GraphRange.DAY, ScreenRange.DAY.fetchRange)
        assertEquals(GraphRange.YEAR, ScreenRange.YEAR.fetchRange)
    }

    @Test
    fun availableByType() {
        assertEquals(listOf(ScreenRange.HOUR, ScreenRange.DAY, ScreenRange.MONTH, ScreenRange.YEAR), ScreenRange.available("temp"))
        assertEquals(
            listOf(ScreenRange.HOUR, ScreenRange.DAY, ScreenRange.WEEK, ScreenRange.MONTH, ScreenRange.YEAR),
            ScreenRange.available("counter")
        )
        assertEquals(ScreenRange.available("temp"), ScreenRange.available("Waterflow"))
        assertEquals(ScreenRange.available("temp"), ScreenRange.available(null))
    }

    @Test
    fun resolveFallsBackToDay() {
        assertEquals(ScreenRange.WEEK, ScreenRange.resolve("week", "counter"))
        assertEquals(ScreenRange.DAY, ScreenRange.resolve("week", "temp"))
        assertEquals(ScreenRange.YEAR, ScreenRange.resolve("year", "Waterflow"))
        assertEquals(ScreenRange.DAY, ScreenRange.resolve(null, "temp"))
        assertEquals(ScreenRange.DAY, ScreenRange.resolve("hour", "temp"))
    }

    @Test
    fun hourStartsInTheLastHour() {
        val end = 10 * ScreenRange.HOUR_MS
        val v = ScreenRange.HOUR.initialViewport(0L, end)
        assertEquals(end - ScreenRange.HOUR_MS, v.start)
        assertEquals(end, v.end)
        assertTrue(v.isZoomed)
        val all = ScreenRange.DAY.initialViewport(0L, end)
        assertEquals(0L, all.start)
        assertEquals(end, all.end)
        // less than an hour of data: the whole data
        val short = ScreenRange.HOUR.initialViewport(0L, 30 * 60_000L)
        assertEquals(0L, short.start)
    }
}
