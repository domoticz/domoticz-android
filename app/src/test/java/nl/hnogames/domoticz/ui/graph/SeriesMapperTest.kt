package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.graph.GraphFixtures.row
import nl.hnogames.domoticz.ui.graph.GraphFixtures.rows
import nl.hnogames.domoticz.ui.graph.GraphFixtures.utc
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesMapperTest {
    private fun map(name: String, sensor: String, range: GraphRange, sign: String? = null) =
        SeriesMapper.map(rows(name), sensor, range, sign)

    private fun List<ChartSeries>.id(id: String) = firstOrNull { it.id == id }
    private fun List<ChartSeries>.ids() = map { it.id }

    @Test
    fun temperatureDay() {
        val s = map("temp_day.json", "temp", GraphRange.DAY, "C")
        assertEquals(listOf("temp", "setpoint", "humidity", "barometer"), s.ids())
        val t = s.id("temp")!!
        assertArrayEquals(doubleArrayOf(18.2, 18.4, 23.1), t.v, 0.0)
        assertEquals("°C", t.unit)
        assertEquals(SeriesStyle.AREA, t.style)
        assertNull(t.lo)
        assertEquals(utc(2026, 3, 10, 4, 10), t.t[0])
        assertArrayEquals(doubleArrayOf(19.0, 19.0, 0.0), s.id("setpoint")!!.v, 0.0) // a zero setpoint is kept
        assertEquals("%", s.id("humidity")!!.unit)
        assertEquals(AxisHint.RIGHT, s.id("humidity")!!.axisHint)
        assertEquals("hPa", s.id("barometer")!!.unit)
        assertEquals(AxisHint.RIGHT, s.id("barometer")!!.axisHint)
        assertEquals(1012.5, s.id("barometer")!!.v[1], 0.0)
        assertEquals(AxisHint.LEFT, t.axisHint)
    }

    @Test
    fun temperatureMonthUsesTaWithBand() {
        val s = map("temp_month.json", "temp", GraphRange.MONTH, "F")
        val t = s.id("temp")!!
        assertArrayEquals(doubleArrayOf(10.5, 11.0), t.v, 0.0)
        assertArrayEquals(doubleArrayOf(6.0, 7.5), t.lo!!, 0.0)
        assertArrayEquals(doubleArrayOf(15.0, 14.5), t.hi!!, 0.0)
        assertEquals("°F", t.unit)
        assertEquals(utc(2026, 2, 1), t.t[0])
        // outside the day range a zero humidity or barometer is missing, a zero setpoint is not
        assertArrayEquals(doubleArrayOf(60.0), s.id("humidity")!!.v, 0.0)
        assertArrayEquals(doubleArrayOf(1010.0), s.id("barometer")!!.v, 0.0)
        assertArrayEquals(doubleArrayOf(0.0), s.id("setpoint")!!.v, 0.0)
    }

    @Test
    fun humidityWithoutTemperatureStaysOnTheLeft() {
        val s = SeriesMapper.map(listOf(row("2026-03-10 10:00", "hu" to "50")), "temp", GraphRange.DAY)
        assertEquals(AxisHint.LEFT, s.id("humidity")!!.axisHint)
    }

    @Test
    fun percentageDayKeepsZero() {
        val s = map("percentage_day.json", "Percentage", GraphRange.DAY)
        assertEquals(listOf("value"), s.ids())
        assertArrayEquals(doubleArrayOf(40.0, 0.0, 45.0), s[0].v, 0.0)
        assertEquals("%", s[0].unit)
        assertNull(s[0].lo)
    }

    @Test
    fun percentageMonthHasBand() {
        val s = map("percentage_month.json", "Percentage", GraphRange.MONTH).single()
        assertArrayEquals(doubleArrayOf(30.0, 35.0), s.v, 0.0)
        assertArrayEquals(doubleArrayOf(0.0, 10.0), s.lo!!, 0.0) // a zero minimum is a real minimum
        assertArrayEquals(doubleArrayOf(60.0, 70.0), s.hi!!, 0.0)
    }

    @Test
    fun counterDay() {
        val s = map("counter_day.json", "counter", GraphRange.DAY)
        assertEquals(listOf("counter", "usage", "delivery", "value", "value2"), s.ids())
        assertArrayEquals(doubleArrayOf(120.0, 0.0), s.id("value")!!.v, 0.0)
        assertArrayEquals(doubleArrayOf(30.0, 0.0), s.id("value2")!!.v, 0.0)
        assertArrayEquals(doubleArrayOf(200.0, 210.0), s.id("usage")!!.v, 0.0)
        assertArrayEquals(doubleArrayOf(0.0, 5.0), s.id("delivery")!!.v, 0.0)
        assertEquals(AxisHint.LEFT, s.id("counter")!!.axisHint) // day: same axis as the rest
        assertEquals(SeriesStyle.STEP, s.id("counter")!!.style)
    }

    @Test
    fun counterMonthPutsTheRunningTotalOnTheRight() {
        val s = map("counter_month.json", "counter", GraphRange.MONTH)
        assertArrayEquals(doubleArrayOf(1.5, 2.5), s.id("value")!!.v, 0.0)
        assertArrayEquals(doubleArrayOf(2.5, 3.5), s.id("usage")!!.v, 0.0)
        assertEquals(AxisHint.RIGHT, s.id("counter")!!.axisHint)
        assertEquals(TotalPolicy.LONG_RANGES, s.id("value")!!.total)
    }

    @Test
    fun counterAloneStaysOnTheLeft() {
        val s = SeriesMapper.map(listOf(row("2026-02-01", "c" to "5")), "counter", GraphRange.MONTH)
        assertEquals(AxisHint.LEFT, s.single().axisHint)
    }

    @Test
    fun p1MonthSumsTheTariffs() {
        val s = map("p1_month.json", "counter", GraphRange.MONTH)
        assertArrayEquals(doubleArrayOf(3.75, 2.0), s.id("value")!!.v, 0.0) // 1.25+2.5, 2+0, then 0+0 is missing
        assertNull(s.id("value2")) // v2 is not a line of its own
        assertArrayEquals(doubleArrayOf(0.75), s.id("delivery")!!.v, 0.0) // r1+r2
        assertEquals(utc(2026, 2, 1), s.id("value")!!.t[0])
        assertEquals(2, s.id("value")!!.size)
    }

    @Test
    fun p1DayNeverSums() {
        val s = SeriesMapper.map(listOf(row("2026-02-01 10:00", "v1" to "1", "v2" to "2", "r1" to "3")), "counter", GraphRange.DAY)
        assertEquals(listOf("value2"), s.ids())
    }

    @Test
    fun co2DayAndMonth() {
        val day = map("co2_day.json", "counter", GraphRange.DAY).single()
        assertArrayEquals(doubleArrayOf(600.0, 640.0), day.v, 0.0)
        assertNull(day.lo)
        assertEquals("ppm", day.unit)
        val m = map("co2_month.json", "counter", GraphRange.MONTH).single()
        assertArrayEquals(doubleArrayOf(650.0, 700.0), m.v, 0.0)
        assertArrayEquals(doubleArrayOf(500.0, 550.0), m.lo!!, 0.0)
        assertArrayEquals(doubleArrayOf(900.0, 950.0), m.hi!!, 0.0)
    }

    @Test
    fun luxDayAndMonth() {
        val day = map("lux_day.json", "counter", GraphRange.DAY).single()
        assertEquals("lx", day.unit)
        assertArrayEquals(doubleArrayOf(1500.0, 0.0), day.v, 0.0)
        val m = map("lux_month.json", "counter", GraphRange.MONTH).single()
        assertArrayEquals(doubleArrayOf(2000.0, 2500.0), m.v, 0.0)
        assertArrayEquals(doubleArrayOf(0.0, 0.0), m.lo!!, 0.0) // night: a zero minimum is real
        assertArrayEquals(doubleArrayOf(9000.0, 10000.0), m.hi!!, 0.0)
    }

    @Test
    fun rainIsAStepSeriesWithATotal() {
        val s = map("rain_day.json", "rain", GraphRange.DAY).single()
        assertEquals(SeriesStyle.STEP, s.style)
        assertEquals("mm", s.unit)
        assertEquals(TotalPolicy.ALWAYS, s.total)
        assertArrayEquals(doubleArrayOf(0.0, 0.2, 0.4), s.v, 0.0)
    }

    @Test
    fun windHasSpeedAndDirectionWithItsOwnUnit() {
        val s = map("wind_day.json", "wind", GraphRange.DAY)
        assertEquals(listOf("direction", "speed"), s.ids())
        assertEquals("°", s.id("direction")!!.unit)
        assertArrayEquals(doubleArrayOf(270.0, 0.0), s.id("direction")!!.v, 0.0)
        assertArrayEquals(doubleArrayOf(3.5, 0.0), s.id("speed")!!.v, 0.0)
    }

    @Test
    fun uv() {
        val s = map("uv_day.json", "uv", GraphRange.DAY).single()
        assertEquals("uv", s.id)
        assertArrayEquals(doubleArrayOf(3.5, 3.6), s.v, 0.0)
    }

    @Test
    fun zeroIsMissingOutsideDayAndKeptInDay() {
        val r = listOf(row("2026-02-01 10:00", "mm" to "0.0", "sp" to "0"), row("2026-02-02 10:00", "mm" to "1.5", "sp" to "2"))
        val day = SeriesMapper.map(r, "rain", GraphRange.DAY)
        assertEquals(2, day.id("rain")!!.size)
        assertEquals(2, day.id("speed")!!.size)
        for (range in listOf(GraphRange.WEEK, GraphRange.MONTH, GraphRange.YEAR)) {
            val s = SeriesMapper.map(r, "rain", range)
            assertArrayEquals(doubleArrayOf(1.5), s.id("rain")!!.v, 0.0)
            assertArrayEquals(doubleArrayOf(2.0), s.id("speed")!!.v, 0.0)
        }
    }

    @Test
    fun seriesWithoutPointsAreLeftOut() {
        val s = SeriesMapper.map(listOf(row("2026-02-01", "mm" to "0")), "rain", GraphRange.MONTH)
        assertTrue(s.isEmpty())
        assertTrue(SeriesMapper.map(emptyList(), "temp", GraphRange.DAY).isEmpty())
    }

    @Test
    fun bothDateShapesParseBadOnesAreSkippedAndInputIsSorted() {
        val s = map("dates.json", "temp", GraphRange.DAY).single()
        assertArrayEquals(longArrayOf(utc(2026, 3, 10), utc(2026, 3, 10, 10, 5), utc(2026, 3, 10, 10, 10)), s.t)
        assertArrayEquals(doubleArrayOf(1.0, 2.0, 3.0), s.v, 0.0)
    }

    @Test
    fun fiveMinuteNeighboursKeepDistinctExactTimes() {
        // in 2026 a Float x has a spacing of about two minutes: the old chart merged neighbours
        val r = (0 until 12).map { row("2026-12-18 10:%02d".format(it * 5), "te" to "$it") }
        val s = SeriesMapper.map(r, "temp", GraphRange.DAY).single()
        for (i in 0 until 12) assertEquals(utc(2026, 12, 18, 10, i * 5), s.t[i])
        for (i in 1 until 12) assertEquals(300_000L, s.t[i] - s.t[i - 1])
    }

    @Test
    fun counterStaysExactAsDouble() {
        val s = SeriesMapper.map(listOf(row("2026-02-01", "c" to "123456.789", "v" to "1")), "counter", GraphRange.MONTH)
        assertEquals(123456.789, s.id("counter")!!.v[0], 0.0)
        assertNotNull(s.id("value"))
    }

    @Test
    fun anUnreadableValueDropsOnlyItsOwnPoint() {
        val r = listOf(row("2026-02-01 10:00", "te" to "N/A", "hu" to "50"), row("2026-02-01 10:05", "te" to "2", "hu" to "x"))
        val s = SeriesMapper.map(r, "temp", GraphRange.DAY)
        assertArrayEquals(doubleArrayOf(2.0), s.id("temp")!!.v, 0.0)
        assertArrayEquals(doubleArrayOf(50.0), s.id("humidity")!!.v, 0.0)
    }
}
