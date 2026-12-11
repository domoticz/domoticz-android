package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticzapi.DomoticzValues.Device.Thermostat.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SetpointMathTest {
    private fun control(min: Double? = null, max: Double? = null, step: Double = 0.5, value: Double = 20.0) =
        DeviceControl.Setpoint(value, step, min, max, "C")

    @Test
    fun deviceBoundsWinOverThePreference() {
        val s = SetpointMath.spec(control(min = 5.0, max = 25.0), 10.0, 30.0)
        assertEquals(5.0, s.min, 0.0)
        assertEquals(25.0, s.maxValue, 0.0)
    }

    @Test
    fun missingBoundsFallBackToThePreferenceOneByOne() {
        val s = SetpointMath.spec(control(min = 5.0), 10.0, 30.0)
        assertEquals(5.0, s.min, 0.0)
        assertEquals(30.0, s.maxValue, 0.0)
        assertEquals(10.0, SetpointMath.spec(control(), 10.0, 30.0).min, 0.0)
    }

    @Test
    fun invertedBoundsAreSwapped() {
        val s = SetpointMath.spec(control(min = 30.0, max = 10.0), 0.0, 0.0)
        assertEquals(10.0, s.min, 0.0)
        assertEquals(30.0, s.maxValue, 0.0)
    }

    @Test
    fun aStepThatIsNotPositiveBecomesHalf() {
        for (bad in listOf(0.0, -1.0, Double.NaN)) {
            val s = SetpointMath.spec(control(step = bad), 10.0, 30.0)
            assertEquals(0.5, s.step, 0.0)
            assertEquals(40, s.steps)
        }
    }

    @Test
    fun nonFiniteBoundsAreTreatedAsMissing() {
        val s = SetpointMath.spec(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, 0.5)
        assertEquals(0.0, s.min, 0.0)
        assertEquals(0, s.steps)
        val t = SetpointMath.spec(10.0, Double.NaN, Double.POSITIVE_INFINITY)
        assertEquals(10.0, t.min, 0.0)
        assertEquals(0.5, t.step, 0.0)
        assertEquals(0, t.steps)
    }

    @Test
    fun anUnboundedStepCountIsCapped() {
        for ((min, max, step) in listOf(Triple(0.0, 1e9, 0.001), Triple(-1e308, 1e308, 0.5), Triple(0.0, 1e12, 1e-9))) {
            val s = SetpointMath.spec(min, max, step)
            assertEquals("$min $max $step", SetpointMath.MAX_STEPS, s.steps)
            assertTrue("$min $max $step", s.step > 0.0 && s.step.isFinite())
            assertEquals(min, s.min, 0.0)
            // the last stop reaches the top of the range, within float error
            assertTrue("$min $max $step", Math.abs(s.maxValue - max) <= Math.abs(max) * 1e-9 + 1e-9)
            assertTrue(s.snap(0.0).isFinite())
        }
    }

    @Test
    fun snapStartsFromMinWithoutFloatNoise() {
        val s = SetpointMath.spec(15.0, 25.0, 0.1)
        assertEquals(15.3, s.snap(15.29999), 0.0)
        assertEquals(15.3, s.valueAt(3), 0.0)
        assertEquals(20.7, s.snap(20.68), 0.0)
        assertEquals("20.7", s.format(s.snap(20.68)))
        assertEquals(100, s.steps)
        // an offset min keeps the grid: 10.25 + k * 0.5
        val t = SetpointMath.spec(10.25, 20.0, 0.5)
        assertEquals(10.75, t.snap(10.7), 0.0)
    }

    @Test
    fun clampKeepsTheValueInsideTheBounds() {
        val s = SetpointMath.spec(10.0, 30.0, 0.5)
        assertEquals(10.0, s.snap(-5.0), 0.0)
        assertEquals(30.0, s.snap(99.0), 0.0)
        assertEquals(30.0, s.snap(Double.POSITIVE_INFINITY), 0.0)
    }

    @Test
    fun plusAndMinusStopAtTheBounds() {
        val s = SetpointMath.spec(10.0, 11.0, 0.5)
        assertEquals(10.5, s.plus(10.0), 0.0)
        assertEquals(11.0, s.plus(10.5), 0.0)
        assertEquals(11.0, s.plus(11.0), 0.0)
        assertEquals(10.5, s.minus(11.0), 0.0)
        assertEquals(10.0, s.minus(10.0), 0.0)
        // a value outside the range steps from the clamped value
        assertEquals(10.5, s.plus(2.0), 0.0)
    }

    @Test
    fun aNaNSetpointStartsInsideTheBounds() {
        val s = SetpointMath.spec(10.0, 30.0, 0.5)
        val start = s.snap(Double.NaN)
        assertTrue(start in 10.0..30.0)
        assertEquals(20.0, start, 0.0)
        assertEquals(s.steps / 2, s.indexOf(Double.NaN))
        assertEquals("", s.format(Double.NaN))
    }

    @Test
    fun theRangeIsAWholeNumberOfSteps() {
        // 10..11 in steps of 0.4: the stops are 10, 10.4, 10.8 and the last one is 10.8, not 11
        val s = SetpointMath.spec(10.0, 11.0, 0.4)
        assertEquals(2, s.steps)
        assertEquals(10.8, s.maxValue, 0.0)
        assertEquals(10.8, s.snap(11.0), 0.0)
        assertEquals(0, SetpointMath.spec(10.0, 10.0, 0.5).steps)
        assertEquals(10.0, SetpointMath.spec(10.0, 10.0, 0.5).plus(10.0), 0.0)
    }

    @Test
    fun indexAndValueRoundTrip() {
        val s = SetpointMath.spec(10.0, 30.0, 0.5)
        for (i in 0..s.steps) assertEquals(i, s.indexOf(s.valueAt(i)))
        assertEquals(0, s.indexOf(10.0))
        assertEquals(40, s.indexOf(30.0))
        assertEquals(21.5, s.valueAt(23), 0.0)
        assertEquals(40, s.indexOf(500.0))
        assertEquals(30.0, s.valueAt(500), 0.0)
        assertEquals(10.0, s.valueAt(-3), 0.0)
    }

    @Test
    fun formatUsesTheDecimalsOfTheStep() {
        assertEquals("21.0", SetpointMath.spec(10.0, 30.0, 0.5).format(21.0))
        assertEquals("21", SetpointMath.spec(10.0, 30.0, 1.0).format(21.0))
        assertEquals("21.25", SetpointMath.spec(10.0, 30.0, 0.25).format(21.25))
        assertEquals("21.5", SetpointMath.spec(10.0, 30.0, 0.5).format(21.5))
        assertEquals(1, SetpointMath.spec(10.0, 30.0, 0.5).decimals)
        assertEquals(0, SetpointMath.spec(10.0, 30.0, 1.0).decimals)
        assertEquals(0, SetpointMath.spec(10.0, 30.0, 2.0).decimals)
    }

    @Test
    fun actionIsPlusWhenRaisingOrEqualAndMinWhenLowering() {
        assertEquals(Action.PLUS, SetpointMath.action(20.0, 21.0))
        assertEquals(Action.PLUS, SetpointMath.action(20.0, 20.0))
        assertEquals(Action.MIN, SetpointMath.action(20.0, 19.5))
        assertEquals(Action.PLUS, SetpointMath.action(Double.NaN, 19.5))
    }
}
