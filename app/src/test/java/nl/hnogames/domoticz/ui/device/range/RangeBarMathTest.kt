package nl.hnogames.domoticz.ui.device.range

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeBarMathTest {
    private val d = 1e-9
    private fun r(from: Double, to: Double, c: Int = 0xFF000000.toInt() or (to.toInt() and 0xFF)) = RangeStop(from, to, c)
    private fun layout(value: Double?, vararg ranges: RangeStop) = RangeBarMath.layout(RangeBar(ranges.toList(), value))!!

    @Test
    fun oneRange() {
        val l = layout(25.0, r(0.0, 50.0, 1))
        assertEquals(0.0, l.min, d); assertEquals(50.0, l.max, d)
        assertFalse(l.descending)
        assertEquals(listOf(RangeSegment(0.0, 1.0, 1)), l.segments)
        assertEquals(listOf(RangeGradientStop(0.0, 1), RangeGradientStop(1.0, 1)), l.stops)
        assertEquals(0.5, l.valueFraction!!, d)
        assertEquals(0.0, l.originFraction, d)
        assertEquals(0.0 to 0.5, l.lit)
    }

    @Test
    fun noRangesOrNoSpanGivesNull() {
        assertNull(RangeBarMath.layout(RangeBar(emptyList(), 1.0)))
        assertNull(RangeBarMath.layout(RangeBar(listOf(RangeStop(1.0, 1.0, 0)), 1.0)))
    }

    @Test
    fun touchingRangesBlendAroundTheBoundary() {
        val l = layout(null, r(0.0, 50.0, 1), r(50.0, 100.0, 2))
        assertEquals(4, l.stops.size)
        assertEquals(RangeGradientStop(0.0, 1), l.stops[0])
        assertEquals(0.49, l.stops[1].fraction, d); assertEquals(1, l.stops[1].argb)
        assertEquals(0.51, l.stops[2].fraction, d); assertEquals(2, l.stops[2].argb)
        assertEquals(RangeGradientStop(1.0, 2), l.stops[3])
        assertNull(l.valueFraction)
        assertNull(l.lit)
    }

    @Test
    fun aGapKeepsHardEnds() {
        // Gas: 0..0.03, 0.03..0.06, gap, 0.08..0.1
        val l = layout(0.027, r(0.0, 0.03, 1), r(0.03, 0.06, 2), r(0.08, 0.1, 3))
        assertEquals(3, l.segments.size)
        assertEquals(0.6, l.segments[1].end, d)
        assertEquals(0.8, l.segments[2].start, d)
        assertEquals(0.8, l.stops[4].fraction, d)
        assertEquals(1.0, l.stops[5].fraction, d)
        assertEquals(0.6, l.stops[3].fraction, d)
        assertEquals(0.27, l.valueFraction!!, d)
    }

    @Test
    fun descendingMirrorsTheTrack() {
        // state of charge 100 -> 0, full battery
        val l = layout(100.0, r(100.0, 75.0, 1), r(75.0, 25.0, 2), r(25.0, 0.0, 3))
        assertTrue(l.descending)
        assertEquals(0.0, l.min, d); assertEquals(100.0, l.max, d)
        assertEquals(0.0, l.valueFraction!!, d)
        assertEquals(1.0, l.originFraction, d)
        assertEquals(0.0 to 1.0, l.lit)
        assertEquals(listOf(1, 2, 3), l.segments.map { it.argb })
        assertEquals(0.0, l.segments[0].start, d); assertEquals(0.25, l.segments[0].end, d)
        assertEquals(0.75, l.segments[2].start, d)
        val half = layout(50.0, r(100.0, 0.0, 1))
        assertEquals(0.5 to 1.0, half.lit)
    }

    @Test
    fun zeroCrossing() {
        val b = layout(-500.0, r(-1000.0, 0.0, 1), r(0.0, 1000.0, 2))
        assertEquals(0.5, b.originFraction, d)
        assertEquals(0.25, b.valueFraction!!, d)
        assertEquals(0.25 to 0.5, b.lit)
        assertEquals(0.5 to 0.75, layout(500.0, r(-1000.0, 0.0, 1), r(0.0, 1000.0, 2)).lit)
        val t = layout(8.7, r(-30.0, 0.0), r(0.0, 15.0), r(15.0, 25.0), r(25.0, 40.0))
        assertEquals(30.0 / 70.0, t.originFraction, d)
        assertEquals(38.7 / 70.0, t.valueFraction!!, d)
        assertEquals(30.0 / 70.0 to 38.7 / 70.0, t.lit)
    }

    @Test
    fun aDescendingAxisThatCrossesZeroMirrorsTheOrigin() {
        val l = layout(0.0, r(1000.0, 0.0), r(0.0, -1000.0))
        assertEquals(0.5, l.originFraction, d)
        val neg = layout(-250.0, r(1000.0, 0.0), r(0.0, -1000.0))
        assertEquals(0.5 to 0.625, neg.lit)
    }

    @Test
    fun valuesOutsideTheAxisAreClamped() {
        val temp = layout(95.0, r(0.0, 50.0), r(50.0, 90.0))
        assertEquals(1.0, temp.valueFraction!!, d)
        assertEquals(0.0 to 1.0, temp.lit)
        val rain = layout(0.0, r(2.0, 1000.0))
        assertEquals(0.0, rain.valueFraction!!, d)
        assertEquals(0.0 to 0.0, rain.lit)
        val sp = layout(15.0, r(20.0, 25.0), r(25.0, 30.0))
        assertEquals(0.0, sp.valueFraction!!, d)
        assertEquals(0.0, sp.originFraction, d)
    }

    @Test
    fun smallSegmentsGetANarrowerBlend() {
        // 1% and 99%: the blend is half of the small segment
        val l = layout(null, r(0.0, 1.0, 1), r(1.0, 100.0, 2))
        assertEquals(0.01 - 0.0025, l.stops[1].fraction, d)
        assertEquals(0.01 + 0.0025, l.stops[2].fraction, d)
        val wide = layout(null, r(0.0, 50.0), r(50.0, 100.0))
        assertEquals(0.02, wide.stops[2].fraction - wide.stops[1].fraction, d)
    }

    @Test
    fun aNaNValueIsTreatedAsNone() {
        val l = layout(Double.NaN, r(0.0, 10.0))
        assertNull(l.valueFraction)
        assertNull(l.lit)
        assertNotNull(RangeBarMath.layout(RangeBar(listOf(r(0.0, 10.0)), Double.POSITIVE_INFINITY)))
        assertNull(RangeBarMath.layout(RangeBar(listOf(r(0.0, 10.0)), Double.POSITIVE_INFINITY))!!.valueFraction)
    }

    @Test
    fun touchingNeighboursShareTheirBlendStops() {
        val l = layout(null, r(0.0, 50.0, 1), r(50.0, 100.0, 2))
        val a = RangeBarMath.stopsFor(l, 0)
        assertEquals(listOf(1, 1, 2), a.map { it.argb })
        assertEquals(0.51, a[2].fraction, d)
        val b = RangeBarMath.stopsFor(l, 1)
        assertEquals(listOf(1, 2, 2), b.map { it.argb })
        assertEquals(0.49, b[0].fraction, d)
        assertTrue(a.zipWithNext().all { it.first.fraction <= it.second.fraction })
    }

    @Test
    fun aGapKeepsOnlyTheOwnStops() {
        val l = layout(null, r(0.0, 0.03, 1), r(0.03, 0.06, 2), r(0.08, 0.1, 3))
        assertEquals(listOf(3, 3), RangeBarMath.stopsFor(l, 2).map { it.argb })
        assertEquals(listOf(1, 1, 2), RangeBarMath.stopsFor(l, 0).map { it.argb })
        assertEquals(listOf(1, 2, 2), RangeBarMath.stopsFor(l, 1).map { it.argb })
    }

    @Test
    fun stopsForABadIndexIsEmpty() {
        val l = layout(null, r(0.0, 10.0))
        assertTrue(RangeBarMath.stopsFor(l, -1).isEmpty())
        assertTrue(RangeBarMath.stopsFor(l, 1).isEmpty())
        assertEquals(2, RangeBarMath.stopsFor(l, 0).size)
    }

    @Test
    fun endValuesFollowTheDrawingDirection() {
        assertEquals(0.0 to 100.0, RangeBarMath.endValues(layout(null, r(0.0, 50.0), r(50.0, 100.0))))
        assertEquals(100.0 to 0.0, RangeBarMath.endValues(layout(null, r(100.0, 50.0), r(50.0, 0.0))))
    }
}
