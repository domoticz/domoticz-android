package nl.hnogames.domoticz.ui.triggers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadiusScaleTest {
    @Test fun endsMapToRangeEnds() {
        assertEquals(50, RadiusScale.toMetres(0.0))
        assertEquals(10000, RadiusScale.toMetres(1.0))
        assertEquals(0.0, RadiusScale.toPosition(50), 1e-9)
        assertEquals(1.0, RadiusScale.toPosition(10000), 1e-9)
    }

    @Test fun clampsOutOfRange() {
        assertEquals(50, RadiusScale.toMetres(-3.0))
        assertEquals(10000, RadiusScale.toMetres(7.0))
        assertEquals(50, RadiusScale.toMetres(Double.NaN))
        assertEquals(0.0, RadiusScale.toPosition(1), 1e-9)
        assertEquals(1.0, RadiusScale.toPosition(99999), 1e-9)
    }

    @Test fun monotonicOverTheWholeSlider() {
        var last = 0
        for (i in 0..100_000) {
            val m = RadiusScale.toMetres(i / 100_000.0)
            assertTrue("at $i: $m < $last", m >= last)
            assertTrue(m in TriggerRadius.RANGE)
            last = m
        }
    }

    @Test fun defaultIsReachableExactly() {
        assertEquals(TriggerRadius.DEFAULT, RadiusScale.toMetres(RadiusScale.toPosition(TriggerRadius.DEFAULT)))
    }

    @Test fun everySteppedValueRoundTrips() {
        var m = TriggerRadius.MIN
        while (m <= TriggerRadius.MAX) {
            assertEquals(m, RadiusScale.toMetres(RadiusScale.toPosition(m)))
            m += RadiusScale.stepFor(m.toDouble())
        }
    }

    @Test fun roundsToSensibleSteps() {
        for (i in 0..10_000) {
            val m = RadiusScale.toMetres(i / 10_000.0)
            assertEquals("$m", 0, m % RadiusScale.stepFor(m.toDouble()))
        }
    }

    @Test fun positionIsMonotonic() {
        var last = -1.0
        for (m in TriggerRadius.RANGE step 10) {
            val p = RadiusScale.toPosition(m)
            assertTrue(p >= last)
            last = p
        }
    }
}
