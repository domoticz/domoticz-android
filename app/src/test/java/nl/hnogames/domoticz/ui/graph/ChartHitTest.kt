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

    @Test
    fun windowRestrictedHitIgnoresTheOutsideNeighbour() {
        val a = series("a", 0, 10, 20, 30)
        // window 12..28 min holds only the point at 20; the point at 10 is nearer to 11 but outside
        val r = ChartHit.hit(listOf(a), t0 + 11 * min, t0 + 12 * min, t0 + 28 * min)!!
        assertEquals(t0 + 20 * min, r.t)
        assertEquals(2, r.items.single().index)
        // window 8..12 holds the point at 10, although 20 would be nearer to x = 16
        assertEquals(t0 + 10 * min, ChartHit.hit(listOf(a), t0 + 16 * min, t0 + 8 * min, t0 + 12 * min)!!.t)
    }

    @Test
    fun seriesWithoutAPointInTheWindowIsSkipped() {
        val a = series("a", 0, 10)
        val b = series("b", 20, 30, 40)
        val r = ChartHit.hit(listOf(a, b), t0 + 25 * min, t0 + 22 * min, t0 + 35 * min)!!
        assertEquals("b", r.items.single().id)
        assertEquals(t0 + 30 * min, r.t)
        assertNull(ChartHit.hit(listOf(a), t0, t0 + 50 * min, t0 + 60 * min))
    }

    @Test
    fun nanValuesAreSkipped() {
        val t = longArrayOf(10, 20, 30)
        val v = doubleArrayOf(1.0, Double.NaN, 3.0)
        assertEquals(0, ChartHit.nearest(t, v, 19, 0, 3))
        assertEquals(2, ChartHit.nearest(t, v, 21, 0, 3))
        assertEquals(-1, ChartHit.nearest(t, doubleArrayOf(Double.NaN, Double.NaN, Double.NaN), 20, 0, 3))
    }

    @Test
    fun slopDecision() {
        assertEquals(ScrubMath.Slop.PENDING, ScrubMath.classify(3f, 3f, 8f))
        assertEquals(ScrubMath.Slop.SCRUB, ScrubMath.classify(10f, 4f, 8f))
        assertEquals(ScrubMath.Slop.SCRUB, ScrubMath.classify(-9f, 9f, 8f))
        assertEquals(ScrubMath.Slop.VERTICAL, ScrubMath.classify(2f, -12f, 8f))
    }

    @Test
    fun primaryTEqualsTheHitTime() {
        val nan = Double.NaN
        val a = ChartSeries("a", "", AxisHint.LEFT, SeriesStyle.LINE, longArrayOf(t0, t0 + min, t0 + 2 * min, t0 + 10 * min), doubleArrayOf(1.0, nan, 3.0, 4.0))
        val allNan = ChartSeries("n", "", AxisHint.LEFT, SeriesStyle.LINE, longArrayOf(t0, t0 + min), doubleArrayOf(nan, nan))
        val empty = ChartSeries("e", "", AxisHint.LEFT, SeriesStyle.LINE, LongArray(0), DoubleArray(0))
        val lists = listOf(listOf(a), listOf(allNan, a), listOf(empty), listOf(allNan), emptyList())
        val windows = listOf(Long.MIN_VALUE to Long.MAX_VALUE, t0 + min to t0 + 3 * min, t0 + 5 * min to t0 + 9 * min)
        for (list in lists) for ((w0, w1) in windows) {
            for (x in listOf(t0 - 99 * min, t0, t0 + min, t0 + 90_000, t0 + 5 * min, t0 + 6 * min, t0 + 10 * min, t0 + 99 * min)) {
                assertEquals(ChartHit.hit(list, x, w0, w1)?.t ?: ChartHit.NO_T, ChartHit.primaryT(list, x, w0, w1))
            }
        }
    }

    @Test
    fun primaryTGivesTheSentinelWithoutAnInWindowFinitePoint() {
        val nan = Double.NaN
        val allNan = ChartSeries("n", "", AxisHint.LEFT, SeriesStyle.LINE, longArrayOf(t0, t0 + min), doubleArrayOf(nan, nan))
        val a = ChartSeries("a", "", AxisHint.LEFT, SeriesStyle.LINE, longArrayOf(t0, t0 + min), doubleArrayOf(1.0, 2.0))
        assertEquals(ChartHit.NO_T, ChartHit.primaryT(listOf(allNan), t0, Long.MIN_VALUE, Long.MAX_VALUE))
        assertEquals(ChartHit.NO_T, ChartHit.primaryT(listOf(a), t0, t0 + 5 * min, t0 + 9 * min))
        assertEquals(ChartHit.NO_T, ChartHit.primaryT(emptyList(), t0, Long.MIN_VALUE, Long.MAX_VALUE))
    }
}
