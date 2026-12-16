package nl.hnogames.domoticz.ui.energy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyDayChartMathTest {
    private fun p(t: Long, g: Float, s: Float = g, gap: Boolean = false) = StackPoint(t, g, g, g, s, gap)

    private fun runs(points: List<StackPoint>, maxY: Float = 1000f) =
        EnergyDayChartMath.runs(points, maxY, 0L, 100L, 10f, 110f, 5f, 105f)

    @Test
    fun scalesToThePlot() {
        val r = runs(listOf(p(0, 0f), p(50, 500f, 1000f), p(100, 1000f))).single()
        assertEquals(listOf(10f, 60f, 110f), r.x.toList())
        assertEquals(listOf(105f, 55f, 5f), r.tops[0].toList()) // grid
        assertEquals(listOf(105f, 5f, 5f), r.tops[3].toList()) // total
    }

    @Test
    fun emptyAndDegenerateInput() {
        assertTrue(runs(emptyList()).isEmpty())
        assertTrue(runs(listOf(p(0, 1f))).isEmpty()) // one point fills nothing
        assertTrue(EnergyDayChartMath.runs(listOf(p(0, 1f), p(5, 1f)), 10f, 5L, 5L, 0f, 10f, 0f, 10f).isEmpty())
        assertTrue(EnergyDayChartMath.runs(listOf(p(0, 1f), p(5, 1f)), 10f, 0L, 5L, 10f, 10f, 0f, 10f).isEmpty())
        assertNull(EnergyDayChartMath.timeSpan(emptyList()))
        assertNull(EnergyDayChartMath.timeSpan(listOf(p(5, 1f))))
    }

    @Test
    fun gapSplitsTheRuns() {
        val r = runs(listOf(p(0, 1f), p(10, 1f), p(50, 1f, gap = true), p(60, 1f), p(70, 1f)))
        assertEquals(2, r.size)
        assertEquals(2, r[0].x.size)
        assertEquals(3, r[1].x.size)
    }

    @Test
    fun nonFinitePointsEndARunAndAreNeverDrawn() {
        val r = runs(listOf(p(0, 1f), p(10, 1f), p(20, Float.NaN), p(30, 1f), p(40, Float.POSITIVE_INFINITY), p(50, 1f), p(60, 1f)))
        assertEquals(2, r.size)
        for (run in r) {
            assertTrue(run.x.all { it.isFinite() })
            assertTrue(run.tops.all { layer -> layer.all { it.isFinite() } })
        }
    }

    @Test
    fun valuesAreClampedAndLayersNeverCross() {
        val bad = StackPoint(0, g = -50f, bg = -60f, bs = 5000f, s = 10f, gapBefore = false)
        val r = runs(listOf(bad, bad.copy(t = 100))).single()
        for (i in r.x.indices) {
            for (l in 0..3) assertTrue(r.tops[l][i] in 5f..105f)
            for (l in 1..3) assertTrue(r.tops[l][i] <= r.tops[l - 1][i]) // y grows downwards
        }
    }

    @Test
    fun badMaxYFallsBackToTheDefaultScale() {
        for (m in listOf(0f, -3f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val r = runs(listOf(p(0, 500f), p(100, 500f)), m).single()
            assertEquals(55f, r.tops[0][0], 0.001f)
        }
    }

    @Test
    fun timeOutsideTheSpanIsClamped() {
        val r = EnergyDayChartMath.runs(listOf(p(-50, 1f), p(500, 1f)), 10f, 0L, 100L, 10f, 110f, 5f, 105f).single()
        assertEquals(listOf(10f, 110f), r.x.toList())
    }

    @Test
    fun timeSpanOfFinitePoints() {
        assertEquals(10L to 90L, EnergyDayChartMath.timeSpan(listOf(p(10, 1f), p(50, Float.NaN), p(90, 1f))))
    }
}
