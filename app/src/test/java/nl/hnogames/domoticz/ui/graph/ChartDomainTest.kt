package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartDomainTest {
    private fun s(id: String, style: SeriesStyle = SeriesStyle.LINE, lo: DoubleArray? = null, hi: DoubleArray? = null) =
        ChartSeries(id, "", AxisHint.LEFT, style, longArrayOf(10, 20, 30, 40, 50), doubleArrayOf(5.0, 6.0, 7.0, 3.0, 9.0), lo, hi)

    @Test
    fun windowKeepsOneNeighbourEachSide() {
        val w = ChartDomain.window(s("a"), 25, 35)
        assertArrayEquals(longArrayOf(20, 30, 40), w.t)
        assertArrayEquals(doubleArrayOf(6.0, 7.0, 3.0), w.v, 0.0)
    }

    @Test
    fun windowOfEverythingIsTheSameSeries() {
        val a = s("a")
        assertSame(a, ChartDomain.window(a, 0, 100))
    }

    @Test
    fun windowCutsTheBandToo() {
        val a = s("a", lo = doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0), hi = doubleArrayOf(6.0, 7.0, 8.0, 9.0, 10.0))
        val w = ChartDomain.window(a, 30, 30)
        assertArrayEquals(doubleArrayOf(2.0, 3.0, 4.0), w.lo!!, 0.0)
        assertArrayEquals(doubleArrayOf(7.0, 8.0, 9.0), w.hi!!, 0.0)
    }

    @Test
    fun extentCountsOnlyThePointsInside() {
        val e = ChartDomain.extent(listOf(s("a")), 20, 40)!!
        assertEquals(3.0, e[0], 0.0)
        assertEquals(7.0, e[1], 0.0)
        assertNull(ChartDomain.extent(listOf(s("a")), 100, 200))
    }

    @Test
    fun extentCountsTheBand() {
        val a = s("a", lo = doubleArrayOf(1.0, 1.0, 1.0, 1.0, 1.0), hi = doubleArrayOf(2.0, 2.0, 12.0, 2.0, 2.0))
        val e = ChartDomain.extent(listOf(a), 0, 100)!!
        assertEquals(1.0, e[0], 0.0)
        assertEquals(12.0, e[1], 0.0)
    }

    @Test
    fun axisHoldsTheThresholdAndSteppedSeriesStartAtZero() {
        val line = ChartDomain.axis(listOf(s("a")), 0, 100, doubleArrayOf(30.0), 6)
        assertTrue(line.hi >= 30.0)
        assertTrue(line.lo <= 3.0)
        assertTrue(line.lo > -10.0)
        val step = ChartDomain.axis(listOf(s("a", SeriesStyle.STEP)), 0, 100, DoubleArray(0), 6)
        assertEquals(0.0, step.lo, 0.0)
    }

    @Test
    fun axisWithNoPointsIsZeroToOne() {
        val a = ChartDomain.axis(listOf(s("a")), 100, 200, DoubleArray(0), 6)
        assertEquals(0.0, a.lo, 0.0)
        assertEquals(1.0, a.hi, 0.0)
    }

    @Test
    fun paletteSlotsAreStableAndOverlaysShareTheBase() {
        assertEquals(0, PaletteSlots.slot("temp", 9))
        assertEquals(PaletteSlots.slot("humidity", 9), PaletteSlots.slot("humidity_ly", 9))
        assertEquals(PaletteSlots.slot("device-42", 9), PaletteSlots.slot("device-42", 9))
        for (id in listOf("a", "b", "device-1", "", "zzzzzzzzzzzzzzzzzzzzzz")) assertTrue(PaletteSlots.slot(id, 9) in 0 until 9)
        assertNotEquals(PaletteSlots.slot("temp", 9), PaletteSlots.slot("setpoint", 9))
    }

    @Test
    fun forCompareGivesOrderStableDistinctSlots() {
        val ids = (1..10).map { "dev$it" }
        val m = PaletteSlots.forCompare(ids)
        assertEquals(8, m.size)
        assertEquals(ids.take(8), m.keys.toList())
        assertEquals((0..7).toList(), m.values.toList())
        assertEquals(m, PaletteSlots.forCompare(ids))
        assertEquals(mapOf("a" to 0, "b" to 1), PaletteSlots.forCompare(listOf("a", "b", "a_ly")))
    }

    @Test
    fun knownIdsKeepTheirSlots() {
        assertEquals(0, PaletteSlots.slot(SeriesMapper.TEMP, 9))
        assertEquals(1, PaletteSlots.slot(SeriesMapper.SETPOINT, 9))
        assertEquals(2, PaletteSlots.slot(SeriesMapper.HUMIDITY, 9))
        assertEquals(3, PaletteSlots.slot(SeriesMapper.BAROMETER, 9))
        assertEquals(1, PaletteSlots.slot(SeriesMapper.COUNTER, 9))
    }

    @Test
    fun colorSlotsSurviveAWindowChange() {
        val st = ChartState(listOf(s("a")), setOf("a"), Viewport(0, 90), colorSlots = mapOf("a" to 4))
        assertEquals(mapOf("a" to 4), st.withViewport(st.viewport.reset()).colorSlots)
    }
}
