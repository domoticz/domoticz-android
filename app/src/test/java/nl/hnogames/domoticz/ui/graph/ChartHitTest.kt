package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartHitTest {
    private val t0 = 1_780_000_000_000L
    private val min = 60_000L

    @Test
    fun nearestFindsTheClosestPoint() {
        val t = longArrayOf(10, 20, 30, 50)
        assertEquals(0, ChartHit.nearest(t, 10))
        assertEquals(1, ChartHit.nearest(t, 21))
        assertEquals(2, ChartHit.nearest(t, 26))
        assertEquals(3, ChartHit.nearest(t, 41)) // 9 from 50, 11 from 30
        assertEquals(2, ChartHit.nearest(t, 39))
        assertEquals(-1, ChartHit.nearest(LongArray(0), 5))
        assertEquals(0, ChartHit.nearest(longArrayOf(7), 1000))
    }

    @Test
    fun aTieGoesToTheEarlierPoint() {
        val t = longArrayOf(10, 20, 30)
        assertEquals(0, ChartHit.nearest(t, 15))
        assertEquals(1, ChartHit.nearest(t, 25))
    }

    @Test
    fun outOfRangeClamps() {
        val t = longArrayOf(10, 20, 30)
        assertEquals(0, ChartHit.nearest(t, Long.MIN_VALUE))
        assertEquals(0, ChartHit.nearest(t, -5))
        assertEquals(2, ChartHit.nearest(t, 31))
        assertEquals(2, ChartHit.nearest(t, Long.MAX_VALUE))
    }

    @Test
    fun boundsOnDuplicates() {
        val t = longArrayOf(1, 2, 2, 2, 3)
        assertEquals(1, ChartHit.lowerBound(t, 2))
        assertEquals(4, ChartHit.upperBound(t, 2))
        assertEquals(5, ChartHit.lowerBound(t, 4))
        assertEquals(0, ChartHit.upperBound(t, 0))
    }

    private fun series(id: String, vararg minutes: Int) =
        ChartSeries(id, "", AxisHint.LEFT, SeriesStyle.LINE, LongArray(minutes.size) { t0 + minutes[it] * min }, DoubleArray(minutes.size) { minutes[it].toDouble() })

    @Test
    fun otherSeriesMatchWithinHalfAStep() {
        val main = series("a", 0, 5, 10, 15, 20)
        val near = series("b", 0, 5, 10, 15, 20) // 5-minute steps: half is 2.5 minutes
        val gap = series("c", 0, 5, 15, 20) // no point near minute 10: the nearest is 5 min away
        val r = ChartHit.hit(listOf(main, near, gap), t0 + 10 * min + 20_000)!!
        assertEquals(t0 + 10 * min, r.t)
        assertEquals(listOf("a", "b"), r.items.map { it.id })
        assertEquals(2, r.items[0].index)
        val off = series("d", 0, 1, 2, 3, 4).let { // steps of 1 minute: half is 30 s
            ChartSeries("d", "", AxisHint.LEFT, SeriesStyle.LINE, longArrayOf(t0 + 10 * min + 40_000, t0 + 11 * min + 40_000, t0 + 12 * min + 40_000), doubleArrayOf(1.0, 2.0, 3.0))
        }
        assertNull(ChartHit.match(off, t0 + 10 * min)) // 40 s away, half a step is 30 s
        assertEquals(0, ChartHit.match(off, t0 + 10 * min + 20_000))
    }

    @Test
    fun theFirstSeriesAlwaysSnapsAndClampsAtTheEdges() {
        val a = series("a", 0, 5, 10)
        assertEquals(t0, ChartHit.hit(listOf(a), t0 - 999 * min)!!.t)
        assertEquals(t0 + 10 * min, ChartHit.hit(listOf(a), t0 + 999 * min)!!.t)
        assertNull(ChartHit.hit(emptyList(), t0))
        assertNull(ChartHit.hit(listOf(series("e")), t0))
    }

    @Test
    fun hitCarriesTheBand() {
        val s = ChartSeries("a", "", AxisHint.LEFT, SeriesStyle.AREA, longArrayOf(1, 2), doubleArrayOf(5.0, 6.0), doubleArrayOf(4.0, 5.0), doubleArrayOf(6.0, 7.0))
        val i = ChartHit.hit(listOf(s), 2)!!.items.single()
        assertEquals(6.0, i.v, 0.0)
        assertEquals(5.0, i.lo!!, 0.0)
        assertEquals(7.0, i.hi!!, 0.0)
    }

    @Test
    fun pixelAndTimeRoundTrip() {
        val left = 48.5
        val width = 1003.0
        val t1 = t0 + 24 * 60 * min
        for (k in 0..200) {
            val t = t0 + k * 7_123_457L % (t1 - t0)
            val x = ChartHit.tToX(t, left, width, t0, t1)
            assertEquals(t, ChartHit.xToT(x, left, width, t0, t1))
        }
        assertEquals(t0, ChartHit.xToT(left, left, width, t0, t1))
        assertEquals(t1, ChartHit.xToT(left + width, left, width, t0, t1))
        assertEquals(left, ChartHit.tToX(t0, left, width, t0, t1), 0.0)
        for (px in listOf(60.0, 311.7, 900.2)) {
            val x = ChartHit.tToX(ChartHit.xToT(px, left, width, t0, t1), left, width, t0, t1)
            assertTrue(Math.abs(x - px) <= width / (t1 - t0) / 2 + 1e-9)
        }
    }

    @Test
    fun matchUsesTheCachedMedianStep() {
        val s = series("a", 0, 5, 10, 15, 20)
        assertEquals(5 * min, s.medianStep)
        assertEquals(2, ChartHit.match(s, t0 + 10 * min + 2 * min))
        val gap = series("c", 0, 5, 15, 20)
        assertNull(ChartHit.match(gap, t0 + 10 * min)) // 5 minutes from both neighbours, half a step is 2.5
    }

    @Test
    fun pixelMappingNeverGivesNanOrInfinity() {
        assertEquals(100L, ChartHit.xToT(5.0, 0.0, 0.0, 100L, 200L))
        assertEquals(100L, ChartHit.xToT(5.0, 0.0, 10.0, 100L, 100L))
        assertEquals(3.0, ChartHit.tToX(150L, 3.0, 0.0, 100L, 200L), 0.0)
        assertEquals(3.0, ChartHit.tToX(150L, 3.0, 10.0, 100L, 100L), 0.0)
    }
}
