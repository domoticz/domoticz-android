package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRedrawThrottleTest {
    @Test
    fun firstCallRuns() {
        assertTrue(WidgetRedrawThrottle.allows(Long.MIN_VALUE, 0))
    }

    @Test
    fun callsInsideTheWindowAreSkipped() {
        assertFalse(WidgetRedrawThrottle.allows(10_000, 10_000))
        assertFalse(WidgetRedrawThrottle.allows(10_000, 10_000 + WidgetRedrawThrottle.WINDOW_MS - 1))
    }

    @Test
    fun callsAfterTheWindowRun() {
        assertTrue(WidgetRedrawThrottle.allows(10_000, 10_000 + WidgetRedrawThrottle.WINDOW_MS))
    }

    @Test
    fun aClockGoingBackRuns() {
        assertTrue(WidgetRedrawThrottle.allows(10_000, 5_000))
    }
}
