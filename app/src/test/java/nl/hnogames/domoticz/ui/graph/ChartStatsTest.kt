package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartStatsTest {
    private val t0 = 1_780_000_000_000L
    private val step = 300_000L
    private fun ts(n: Int) = LongArray(n) { t0 + it * step }
    private fun series(v: DoubleArray, total: TotalPolicy = TotalPolicy.NONE, lo: DoubleArray? = null, hi: DoubleArray? = null) =
        ChartSeries("s", "", AxisHint.LEFT, SeriesStyle.LINE, ts(v.size), v, lo, hi, total)

    @Test
    fun minMaxAvgLastWithTimes() {
        val s = ChartStats.of(series(doubleArrayOf(10.0, 14.0, 6.0, 12.0)), GraphRange.DAY)!!
        assertEquals(6.0, s.min, 0.0)
        assertEquals(t0 + 2 * step, s.minT)
        assertEquals(14.0, s.max, 0.0)
        assertEquals(t0 + step, s.maxT)
        assertEquals(10.5, s.avg, 1e-12)
        assertEquals(12.0, s.last, 0.0)
        assertEquals(t0 + 3 * step, s.lastT)
        assertEquals(4, s.count)
    }

    @Test
    fun minAndMaxIncludeTheBand() {
        val s = series(doubleArrayOf(10.0, 12.0, 11.0), lo = doubleArrayOf(8.0, 11.0, 10.0), hi = doubleArrayOf(12.0, 14.0, 12.0))
        val r = ChartStats.of(s, GraphRange.MONTH)!!
        assertEquals(8.0, r.min, 0.0)
        assertEquals(t0, r.minT)
        assertEquals(14.0, r.max, 0.0)
        assertEquals(t0 + step, r.maxT)
        assertEquals(11.0, r.avg, 1e-12) // the mean is of the line
    }

    @Test
    fun totalOnlyForSeriesWithATotalPolicy() {
        val v = doubleArrayOf(1.0, 2.0, 3.5)
        assertNull(ChartStats.of(series(v), GraphRange.MONTH)!!.total)
        assertEquals(6.5, ChartStats.of(series(v, TotalPolicy.ALWAYS), GraphRange.DAY)!!.total!!, 1e-12)
        assertEquals(6.5, ChartStats.of(series(v, TotalPolicy.ALWAYS), GraphRange.YEAR)!!.total!!, 1e-12)
        assertNull(ChartStats.of(series(v, TotalPolicy.LONG_RANGES), GraphRange.DAY)!!.total)
        for (r in listOf(GraphRange.WEEK, GraphRange.MONTH, GraphRange.YEAR))
            assertEquals(6.5, ChartStats.of(series(v, TotalPolicy.LONG_RANGES), r)!!.total!!, 1e-12)
        assertFalse(ChartStats.hasTotal(series(v), GraphRange.YEAR))
    }

    @Test
    fun worksOnAViewportSubset() {
        val s = series(doubleArrayOf(100.0, 1.0, 2.0, 3.0, 100.0), TotalPolicy.ALWAYS)
        val r = ChartStats.of(s, GraphRange.DAY, t0 + step, t0 + 3 * step)!! // both ends inclusive
        assertEquals(3, r.count)
        assertEquals(1.0, r.min, 0.0)
        assertEquals(3.0, r.max, 0.0)
        assertEquals(2.0, r.avg, 1e-12)
        assertEquals(3.0, r.last, 0.0)
        assertEquals(6.0, r.total!!, 1e-12)
    }

    @Test
    fun emptyGivesNull() {
        assertNull(ChartStats.of(series(DoubleArray(0)), GraphRange.DAY))
        assertNull(ChartStats.of(series(doubleArrayOf(1.0, 2.0)), GraphRange.DAY, t0 + 1, t0 + step - 1))
        assertNull(ChartStats.of(series(doubleArrayOf(1.0, 2.0)), GraphRange.DAY, t0 + 10 * step, t0 + 11 * step))
        assertTrue(ChartStats.of(series(doubleArrayOf(1.0)), GraphRange.DAY, t0, t0) != null)
    }

    @Test
    fun nanValuesAreIgnored() {
        val s = ChartStats.of(series(doubleArrayOf(10.0, Double.NaN, 4.0, Double.NaN)), GraphRange.DAY)!!
        assertEquals(4.0, s.min, 0.0)
        assertEquals(10.0, s.max, 0.0)
        assertEquals(7.0, s.avg, 1e-12)
        assertEquals(4.0, s.last, 0.0)
        assertEquals(t0 + 2 * step, s.lastT)
        assertEquals(2, s.count)
        assertNull(ChartStats.of(series(doubleArrayOf(Double.NaN, Double.NaN)), GraphRange.DAY))
    }
}
