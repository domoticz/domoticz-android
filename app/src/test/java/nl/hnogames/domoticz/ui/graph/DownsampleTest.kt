package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DownsampleTest {
    private val t0 = 1_780_000_000_000L
    private fun times(n: Int, step: Long = 300_000L) = LongArray(n) { t0 + it * step }
    private fun wave(n: Int) = DoubleArray(n) { Math.sin(it / 20.0) * 10 + it * 0.01 }

    @Test
    fun firstAndLastAreKept() {
        val t = times(1000)
        val v = wave(1000)
        val p = Downsample.lttb(t, v, 100)
        assertEquals(t[0], p.t.first())
        assertEquals(t[999], p.t.last())
        assertEquals(v[0], p.v.first(), 0.0)
        assertEquals(v[999], p.v.last(), 0.0)
    }

    @Test
    fun theOutputSizeIsTheThreshold() {
        for (n in listOf(101, 500, 1000, 12345)) {
            val p = Downsample.lttb(times(n), wave(n), 100)
            assertEquals(100, p.size)
            assertEquals(100, p.v.size)
        }
        assertEquals(3, Downsample.lttb(times(50), wave(50), 3).size)
        assertEquals(3, Downsample.lttb(times(50), wave(50), 1).size) // at least 3
    }

    @Test
    fun smallInputIsReturnedUnchanged() {
        val t = times(100)
        val v = wave(100)
        val same = Downsample.lttb(t, v, 100)
        assertSame(t, same.t)
        assertSame(v, same.v)
        assertSame(t, Downsample.lttb(t, v, 500).t)
        assertEquals(0, Downsample.lttb(LongArray(0), DoubleArray(0), 10).size)
    }

    @Test
    fun aSingleSpikeSurvives() {
        for (at in listOf(1, 137, 500, 998)) {
            val v = DoubleArray(1000)
            v[at] = 50.0
            val p = Downsample.lttb(times(1000), v, 60)
            assertTrue("spike at $at", p.v.any { it == 50.0 })
        }
        val d = DoubleArray(1000) { 20.0 }
        d[640] = -30.0
        assertTrue(Downsample.lttb(times(1000), d, 60).v.any { it == -30.0 })
    }

    @Test
    fun timesStayMonotonic() {
        val p = Downsample.lttb(times(5000), wave(5000), 200)
        for (i in 1 until p.size) assertTrue(p.t[i] > p.t[i - 1])
        val b = Downsample.band(times(5000), wave(5000), wave(5000).map { it - 1 }.toDoubleArray(), wave(5000).map { it + 1 }.toDoubleArray(), 200).single()
        for (i in 1 until b.size) assertTrue(b.t[i] > b.t[i - 1])
    }

    @Test
    fun exactTimesSurvive() {
        // 5-minute neighbours stay exact: every output time is an input time
        val t = times(2000)
        val set = t.toSet()
        assertTrue(Downsample.lttb(t, wave(2000), 150).t.all { it in set })
    }

    @Test
    fun bandBucketsKeepTheExtremes() {
        val n = 1000
        val v = wave(n)
        val lo = DoubleArray(n) { v[it] - 1 }
        val hi = DoubleArray(n) { v[it] + 1 }
        lo[321] = -77.0
        hi[777] = 99.0
        val b = Downsample.band(times(n), v, lo, hi, 50).single()
        assertEquals(50, b.size)
        assertEquals(-77.0, b.lo.min(), 0.0)
        assertEquals(99.0, b.hi.max(), 0.0)
        assertEquals(lo.min(), b.lo.min(), 0.0)
        assertEquals(hi.max(), b.hi.max(), 0.0)
        assertEquals(times(n).first(), b.t.first())
        assertEquals(times(n).last(), b.t.last())
        for (i in 0 until b.size) assertTrue(b.lo[i] <= b.v[i] && b.v[i] <= b.hi[i])
    }

    @Test
    fun smallBandIsKept() {
        val t = times(10)
        val b = Downsample.band(t, DoubleArray(10) { it.toDouble() }, DoubleArray(10) { it - 1.0 }, DoubleArray(10) { it + 1.0 }, 10).single()
        assertArrayEquals(t, b.t)
        assertEquals(-1.0, b.lo[0], 0.0)
    }

    @Test
    fun nanIsSkipped() {
        val t = times(10)
        val v = DoubleArray(10) { it.toDouble() }
        v[3] = Double.NaN
        v[7] = Double.POSITIVE_INFINITY
        val p = Downsample.lttb(t, v, 100)
        assertEquals(8, p.size)
        assertTrue(p.v.all { it.isFinite() })
        assertTrue(p.t.none { it == t[3] || it == t[7] })
        val big = DoubleArray(1000) { it.toDouble() }
        big[500] = Double.NaN
        val q = Downsample.lttb(times(1000), big, 100)
        assertEquals(100, q.size)
        assertTrue(q.v.all { it.isFinite() })
        val b = Downsample.band(times(1000), big, DoubleArray(1000) { Double.NaN }, DoubleArray(1000) { it + 1.0 }, 50).single()
        assertTrue(b.v.all { it.isFinite() } && b.lo.all { it.isFinite() })
    }

    @Test
    fun aGapLongerThanThreeMedianStepsStartsASegment() {
        val a = times(10)
        val b = LongArray(10) { a.last() + 20 * 60_000L + it * 300_000L } // 20 minutes: 4 steps
        val segs = Downsample.segments(a + b)
        assertEquals(listOf(0..9, 10..19), segs)
        assertEquals(300_000L, Downsample.medianStep(a + b))
    }

    @Test
    fun aGapOfExactlyThreeStepsIsNoGap() {
        val a = times(10)
        val b = LongArray(10) { a.last() + 15 * 60_000L + it * 300_000L }
        assertEquals(listOf(0..19), Downsample.segments(a + b))
    }

    @Test
    fun segmentsOfSmallInput() {
        assertEquals(emptyList<IntRange>(), Downsample.segments(LongArray(0)))
        assertEquals(listOf(0..0), Downsample.segments(longArrayOf(5L)))
        assertEquals(listOf(0..1), Downsample.segments(longArrayOf(5L, 5_000_000L)))
        assertEquals(3, Downsample.segments(longArrayOf(0, 1, 2, 3, 100, 101, 102, 1000, 1001, 1002, 1003)).size)
    }

    @Test
    fun lineSegmentsKeepTheGapAndReduceEachRun() {
        val a = times(600)
        val b = LongArray(600) { a.last() + 3_600_000L + it * 300_000L }
        val t = a + b
        val parts = Downsample.lineSegments(t, wave(1200), 100)
        assertEquals(2, parts.size)
        assertEquals(a.first(), parts[0].t.first())
        assertEquals(a.last(), parts[0].t.last())
        assertEquals(b.first(), parts[1].t.first())
        assertEquals(b.last(), parts[1].t.last())
        assertEquals(100, parts.sumOf { it.size })
    }

    @Test
    fun seriesPicksTheMethodAndKeepsSmallOnes() {
        val n = 1000
        val line = ChartSeries("x", "", AxisHint.LEFT, SeriesStyle.LINE, times(n), wave(n))
        assertEquals(80, Downsample.series(line, 80).size)
        assertSame(line, Downsample.series(line, 2000))
        val banded = ChartSeries("y", "", AxisHint.LEFT, SeriesStyle.AREA, times(n), wave(n), DoubleArray(n) { -1.0 }, DoubleArray(n) { 1.0 }, TotalPolicy.NONE)
        val r = Downsample.series(banded, 80)
        assertEquals(80, r.size)
        assertEquals(80, r.lo!!.size)
        assertEquals("y", r.id)
    }

    private fun gapped(n: Int = 600): Triple<LongArray, LongArray, LongArray> {
        val a = times(n)
        val b = LongArray(n) { a.last() + 3_600_000L + it * 300_000L }
        return Triple(a, b, a + b)
    }

    @Test
    fun bandKeepsTheGapAndReducesEachRun() {
        val (a, b, t) = gapped()
        val v = wave(1200)
        val parts = Downsample.band(t, v, DoubleArray(1200) { v[it] - 1 }, DoubleArray(1200) { v[it] + 1 }, 100)
        assertEquals(2, parts.size)
        assertEquals(a.first(), parts[0].t.first())
        assertEquals(a.last(), parts[0].t.last())
        assertEquals(b.first(), parts[1].t.first())
        assertEquals(b.last(), parts[1].t.last())
        assertEquals(100, parts.sumOf { it.size })
        // no bucket reaches over the gap
        assertTrue(parts[0].t.all { it <= a.last() } && parts[1].t.all { it >= b.first() })
    }

    @Test
    fun seriesSegmentsSplitALineAtItsGapsAndKeepTheMetadata() {
        val (a, b, t) = gapped()
        val s = ChartSeries("kwh", "kWh", AxisHint.RIGHT, SeriesStyle.STEP, t, wave(1200), total = TotalPolicy.ALWAYS)
        val parts = Downsample.seriesSegments(s, 100)
        assertEquals(2, parts.size)
        assertEquals(a.last(), parts[0].t.last())
        assertEquals(b.first(), parts[1].t.first())
        for (p in parts) {
            assertEquals("kwh", p.id)
            assertEquals("kWh", p.unit)
            assertEquals(AxisHint.RIGHT, p.axisHint)
            assertEquals(SeriesStyle.STEP, p.style)
            assertEquals(TotalPolicy.ALWAYS, p.total)
        }
        assertEquals(100, parts.sumOf { it.size })
    }

    @Test
    fun seriesSegmentsSplitABandPerRun() {
        val (a, b, t) = gapped()
        val v = wave(1200)
        val lo = DoubleArray(1200) { v[it] - 1 }
        val hi = DoubleArray(1200) { v[it] + 1 }
        lo[10] = -50.0
        hi[900] = 50.0
        val s = ChartSeries("temp", "C", AxisHint.LEFT, SeriesStyle.AREA, t, v, lo, hi)
        val parts = Downsample.seriesSegments(s, 100)
        assertEquals(2, parts.size)
        assertEquals(-50.0, parts[0].lo!!.min(), 0.0)
        assertEquals(50.0, parts[1].hi!!.max(), 0.0)
        assertEquals(parts[0].size, parts[0].hi!!.size)
        assertEquals(a.last(), parts[0].t.last())
        assertEquals(b.first(), parts[1].t.first())
        assertEquals("temp", parts[1].id)
    }

    @Test
    fun seriesSegmentsOfASmallSeriesWithoutGapIsTheSameSeries() {
        val s = ChartSeries("x", "", AxisHint.LEFT, SeriesStyle.LINE, times(50), wave(50))
        assertSame(s, Downsample.seriesSegments(s, 100).single())
    }
}
