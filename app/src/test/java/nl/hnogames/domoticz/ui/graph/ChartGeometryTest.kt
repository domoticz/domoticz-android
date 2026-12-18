package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartGeometryTest {
    // time 0..100 over x 10..110, values over y 100 (bottom) .. 0 (top)
    private val m = PlotMap(0, 100, 10f, 110f, 0f, 100f)

    private fun series(t: LongArray, v: DoubleArray, lo: DoubleArray? = null, hi: DoubleArray? = null, style: SeriesStyle = SeriesStyle.LINE) =
        ChartSeries("a", "", AxisHint.LEFT, style, t, v, lo, hi)

    @Test
    fun mappingRoundTrips() {
        assertEquals(10f, m.x(0), 0.001f)
        assertEquals(110f, m.x(100), 0.001f)
        assertEquals(60f, m.x(50), 0.001f)
        assertEquals(50L, m.t(60f))
        assertEquals(100f, m.y(0.0, 0.0, 10.0), 0.001f)
        assertEquals(0f, m.y(10.0, 0.0, 10.0), 0.001f)
        assertEquals(75f, m.y(2.5, 0.0, 10.0), 0.001f)
    }

    @Test
    fun aFlatAxisDoesNotDivideByZero() {
        assertEquals(100f, m.y(5.0, 5.0, 5.0), 0.001f)
    }

    @Test
    fun lineIsOneCornerPerPoint() {
        val s = series(longArrayOf(0, 50, 100), doubleArrayOf(0.0, 10.0, 5.0))
        assertArrayEquals(floatArrayOf(10f, 100f, 60f, 0f, 110f, 50f), ChartGeometry.lineVertices(s, false, m, 0.0, 10.0), 0.001f)
    }

    @Test
    fun stepLineGoesHorizontalThenVertical() {
        val s = series(longArrayOf(0, 50, 100), doubleArrayOf(0.0, 10.0, 5.0))
        assertArrayEquals(
            floatArrayOf(10f, 100f, 60f, 100f, 60f, 0f, 110f, 0f, 110f, 50f),
            ChartGeometry.lineVertices(s, true, m, 0.0, 10.0), 0.001f
        )
    }

    @Test
    fun aLonePointGetsAHairOfWidth() {
        val v = ChartGeometry.lineVertices(series(longArrayOf(50), doubleArrayOf(5.0)), false, m, 0.0, 10.0)
        assertEquals(4, v.size)
        assertEquals(v[1], v[3], 0.0f)
        assertTrue(v[2] > v[0] && v[2] - v[0] < 0.1f)
        assertEquals(0, ChartGeometry.lineVertices(series(LongArray(0), DoubleArray(0)), false, m, 0.0, 10.0).size)
    }

    @Test
    fun areaClosesToZeroOnTheAxis() {
        val s = series(longArrayOf(0, 100), doubleArrayOf(5.0, 10.0), style = SeriesStyle.AREA)
        // the axis holds zero: the base is the zero line (y 100 of 0..10)
        assertArrayEquals(
            floatArrayOf(10f, 100f, 10f, 50f, 110f, 0f, 110f, 100f),
            ChartGeometry.areaVertices(s, m, 0.0, 10.0), 0.001f
        )
    }

    @Test
    fun areaBaseIsClampedIntoTheAxis() {
        assertEquals(100f, ChartGeometry.areaBase(m, 20.0, 30.0), 0.001f) // zero is below the axis: bottom
        assertEquals(0f, ChartGeometry.areaBase(m, -30.0, -20.0), 0.001f) // above: top
        assertEquals(50f, ChartGeometry.areaBase(m, -10.0, 10.0), 0.001f)
    }

    @Test
    fun bandGoesAlongHighsAndBackAlongLows() {
        val s = series(longArrayOf(0, 100), doubleArrayOf(5.0, 5.0), doubleArrayOf(2.0, 4.0), doubleArrayOf(8.0, 9.0))
        assertArrayEquals(
            floatArrayOf(10f, 20f, 110f, 10f, 110f, 60f, 10f, 80f),
            ChartGeometry.bandVertices(s, m, 0.0, 10.0), 0.001f
        )
        assertEquals(0, ChartGeometry.bandVertices(series(longArrayOf(0), doubleArrayOf(1.0)), m, 0.0, 10.0).size)
    }

    @Test
    fun gutterNeverShrinksAndIsNullWithoutAxis() {
        assertEquals(30f, ChartGeometry.gutter(null, 30f)!!, 0f)
        assertEquals(30f, ChartGeometry.gutter(30f, 20f)!!, 0f)
        assertEquals(40f, ChartGeometry.gutter(30f, 40f)!!, 0f)
        assertNull(ChartGeometry.gutter(30f, null))
    }

    // runs of the full series

    private val min = 60_000L

    private fun every(n: Int, skip: IntRange = IntRange.EMPTY) =
        (0 until n).filter { it !in skip }.let { idx ->
            series(LongArray(idx.size) { idx[it] * min }, DoubleArray(idx.size) { idx[it].toDouble() })
        }

    @Test
    fun aGapStaysAGapInASmallWindow() {
        val s = every(100, 40..59) // 20 minutes without points
        assertEquals(2, ChartDomain.runs(s, 0, 99 * min, 1000).size)
        // a window of a few points around the gap: the median step of the window alone is large, the gap must still show
        val w = ChartDomain.runs(s, 38 * min, 61 * min, 1000)
        assertEquals(2, w.size)
        assertEquals(39 * min, w[0].t.last())
        assertEquals(60 * min, w[1].t.first())
    }

    @Test
    fun aWindowInsideARunIsOneRunWithItsNeighbours() {
        val s = every(100)
        val w = ChartDomain.runs(s, 10 * min, 20 * min, 1000)
        assertEquals(1, w.size)
        assertEquals(9 * min, w[0].t.first())
        assertEquals(21 * min, w[0].t.last())
    }

    @Test
    fun runsAreReducedToTheirShare() {
        val s = every(2000)
        val w = ChartDomain.runs(s, 0, 1999 * min, 100)
        assertEquals(1, w.size)
        assertEquals(100, w[0].size)
        // a window after the data keeps the last point (the line reaches the edge), a window before it the first
        val after = ChartDomain.runs(s, 5000 * min, 6000 * min, 100)
        assertEquals(1, after.size)
        assertEquals(1999 * min, after[0].t.single())
    }

    @Test
    fun withViewportCarriesTheAxisAssignment() {
        val s = every(10)
        val st = ChartState(listOf(s), setOf("a"), Viewport(0, 9 * min))
        val a = st.assignment
        val st2 = st.withViewport(st.viewport.pinch(5 * min, 2.0))
        assertSame(a, st2.assignment)
        assertSame(st.drawn, st2.drawn)
        assertSame(st.dataKey, st2.dataKey)
    }

    @Test
    fun overlayIsMarkedNotGuessedFromTheId() {
        val s = every(10)
        val ly = LastYear.shifted(s)
        assertTrue(ly.overlay)
        assertEquals("a", ly.baseId)
        val other = ChartSeries("x_ly", "", AxisHint.LEFT, SeriesStyle.LINE, longArrayOf(0), doubleArrayOf(0.0))
        assertEquals("x_ly", other.baseId) // a normal series that happens to end in _ly keeps its id
    }
}
