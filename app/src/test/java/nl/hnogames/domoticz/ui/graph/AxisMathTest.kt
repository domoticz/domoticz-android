package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class AxisMathTest {
    private fun isNice(step: Double): Boolean {
        val d = BigDecimal.valueOf(step).stripTrailingZeros()
        return d.unscaledValue().toInt() in setOf(1, 2, 5)
    }

    @Test
    fun niceStepIsOneTwoOrFiveTimesAPowerOfTen() {
        assertEquals(0.1, AxisMath.niceStep(0.3, 5), 0.0)
        assertEquals(2.0, AxisMath.niceStep(7.0, 5), 0.0)
        assertEquals(5.0, AxisMath.niceStep(13.0, 5), 0.0)
        assertEquals(200.0, AxisMath.niceStep(999.0, 5), 0.0)
        assertEquals(200000.0, AxisMath.niceStep(1e6, 5), 0.0)
        for (span in listOf(0.3, 7.0, 13.0, 999.0, 1e6, 1e-6, 123456.0, 1.0, 10.0, 100.0)) {
            for (n in 1..12) assertTrue("$span/$n", isNice(AxisMath.niceStep(span, n)))
        }
    }

    @Test
    fun niceStepOfABadSpanIsOne() {
        assertEquals(1.0, AxisMath.niceStep(0.0, 5), 0.0)
        assertEquals(1.0, AxisMath.niceStep(-3.0, 5), 0.0)
        assertEquals(1.0, AxisMath.niceStep(Double.NaN, 5), 0.0)
    }

    @Test
    fun ticksCoverTheRange() {
        for ((lo, hi) in listOf(0.3 to 7.2, -7.0 to -1.0, 17.3 to 23.9, 0.0 to 1e6, 1013.0 to 1021.5, 0.001 to 0.0043)) {
            val a = AxisMath.ticks(lo, hi)
            val eps = a.step * 1e-6
            assertTrue("$lo..$hi first ${a.lo}", a.lo <= lo + eps)
            assertTrue("$lo..$hi last ${a.hi}", a.hi >= hi - eps)
            for (i in 1 until a.ticks.size) assertEquals(a.step, a.ticks[i] - a.ticks[i - 1], a.step * 1e-9)
        }
    }

    @Test
    fun aFlatSeriesGetsPadding() {
        val a = AxisMath.ticks(20.0, 20.0)
        assertTrue(a.lo < 20.0 && a.hi > 20.0)
        val z = AxisMath.ticks(0.0, 0.0)
        assertTrue(z.lo < 0.0 && z.hi > 0.0)
    }

    @Test
    fun negativesAndZeroCrossing() {
        val n = AxisMath.ticks(-7.0, -1.0)
        assertTrue(n.hi >= -1.0 && n.lo <= -7.0)
        val c = AxisMath.ticks(-3.0, 5.0)
        assertTrue(c.ticks.any { it == 0.0 })
        assertTrue(c.ticks.none { it == 0.0 && 1.0 / it < 0.0 }) // never a negative zero
        assertEquals("0", AxisMath.label(c.ticks.first { it == 0.0 }, c.decimals))
    }

    @Test
    fun includeZeroWidensTheRange() {
        assertEquals(0.0, AxisMath.ticks(80.0, 100.0, includeZero = true).lo, 0.0)
        assertEquals(0.0, AxisMath.ticks(-100.0, -80.0, includeZero = true).hi, 0.0)
        val flatZero = AxisMath.ticks(0.0, 0.0, includeZero = true)
        assertEquals(0.0, flatZero.lo, 0.0)
        assertTrue(flatZero.hi > 0.0)
        assertTrue(AxisMath.ticks(80.0, 100.0).lo > 0.0)
    }

    @Test
    fun theMaxTickCountIsRespected() {
        for (max in 3..12) {
            for ((lo, hi) in listOf(0.0 to 10.0, 0.3 to 7.2, -13.0 to 999.0, 5.0 to 5.0, 1e5 to 1e6, 0.0 to 0.003)) {
                val a = AxisMath.ticks(lo, hi, max)
                assertTrue("max $max $lo..$hi gave ${a.ticks.size}", a.ticks.size <= max && a.ticks.size >= 2)
                assertTrue(a.lo <= lo + a.step * 1e-6 && a.hi >= hi - a.step * 1e-6)
            }
        }
    }

    @Test
    fun labelDecimalsComeFromTheStep() {
        assertEquals(2, AxisMath.decimalsFor(0.25))
        assertEquals(1, AxisMath.decimalsFor(0.5))
        assertEquals(1, AxisMath.decimalsFor(0.1))
        assertEquals(0, AxisMath.decimalsFor(2.0))
        assertEquals(0, AxisMath.decimalsFor(200.0))
        assertEquals(3, AxisMath.decimalsFor(0.002))
        assertEquals(1, AxisMath.ticks(0.0, 1.0).decimals)
        assertEquals("0.25", AxisMath.label(0.25, AxisMath.decimalsFor(0.25)))
        assertEquals("0,25", AxisMath.label(0.25, 2, ','))
    }

    @Test
    fun noFloatDrift() {
        assertEquals("0.3", AxisMath.label(0.1 + 0.2, 1))
        val a = AxisMath.ticks(0.0, 0.5)
        assertEquals(0.1, a.step, 0.0)
        assertEquals(0.3, a.ticks[3], 0.0) // exactly the double 0.3
        assertEquals(listOf("0.0", "0.1", "0.2", "0.3", "0.4", "0.5"), a.ticks.map { AxisMath.label(it, a.decimals) })
        val b = AxisMath.ticks(0.0, 1.0)
        for (t in b.ticks) assertEquals(BigDecimal.valueOf(t).setScale(b.decimals).toPlainString(), AxisMath.label(t, b.decimals))
    }

    @Test
    fun labelsRoundHalfUpAndSkipBadValues() {
        assertEquals("-1.5", AxisMath.label(-1.5, 1))
        assertEquals("2", AxisMath.label(1.5, 0))
        assertEquals("0.0", AxisMath.label(-0.04, 1))
        assertEquals("", AxisMath.label(Double.NaN, 1))
        assertEquals("1000000", AxisMath.label(1e6, 0))
    }

    @Test
    fun aNonFiniteRangeGivesNoTicks() {
        assertTrue(AxisMath.ticks(Double.NaN, 1.0).isEmpty)
        assertTrue(AxisMath.ticks(0.0, Double.POSITIVE_INFINITY).isEmpty)
    }

    @Test
    fun anOverflowingSpanGivesNoTicksInsteadOfCrashing() {
        assertTrue(AxisMath.ticks(-1e308, 1e308).isEmpty)
        assertTrue(AxisMath.ticks(Double.MAX_VALUE, Double.MAX_VALUE).isEmpty) // the 10% pad overflows
        assertTrue(AxisMath.ticks(-Double.MAX_VALUE, Double.MAX_VALUE, includeZero = true).isEmpty)
    }

    @Test
    fun hugeAndTinyRangesDoNotCrash() {
        val big = AxisMath.ticks(1e308, 1e308)
        assertTrue(big.isEmpty || big.ticks.all { it.isFinite() })
        val tiny = AxisMath.ticks(1e-320, 1e-320)
        assertTrue(tiny.isEmpty || tiny.ticks.all { it.isFinite() })
    }
}
