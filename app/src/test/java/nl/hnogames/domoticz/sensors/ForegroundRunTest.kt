package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundRunTest {
    private val hour = 3_600_000L

    private fun state(
        on: Boolean = true,
        interval: Int = 60,
        sensor: PhoneSensor? = PhoneSensor.LIGHT,
        asked: Long = 0,
    ) = SensorState(
        on, interval, sensor?.let { mapOf(it to true) } ?: emptyMap(), null, null, null, null, 0,
        foregroundAt = asked,
    )

    @Test
    fun onlyWhenASensorNeedsTheAppOnScreen() {
        assertTrue(ForegroundRun.due(state(), false, hour))
        assertFalse(ForegroundRun.due(state(on = false), false, hour))
        assertFalse(ForegroundRun.due(state(sensor = null), false, hour))
        assertFalse(ForegroundRun.due(state(sensor = PhoneSensor.BATTERY_LEVEL), false, hour))
    }

    @Test
    fun aLocationSensorIsAskedForWithTheAppOnScreenAndAtAPlace() {
        assertTrue(ForegroundRun.due(state(sensor = PhoneSensor.COORDINATES), false, hour))
        assertTrue(ForegroundRun.locates(state(sensor = PhoneSensor.COORDINATES), false))
        assertFalse(ForegroundRun.locates(state(sensor = PhoneSensor.COORDINATES), true))
        assertFalse(ForegroundRun.locates(state(on = false, sensor = PhoneSensor.COORDINATES), false))
        assertFalse(ForegroundRun.locates(state(sensor = PhoneSensor.LIGHT), false))
        assertFalse(ForegroundRun.locates(null, false))
    }

    @Test
    fun alsoWhenTheRunsAreOverdue() {
        val late = SensorState(true, 15, emptyMap(), null, null, null, null, 0, lastOkAt = hour)
        assertFalse(ForegroundRun.due(late, false, 2 * hour))
        assertTrue(ForegroundRun.due(late, false, 2 * hour + 1))
    }

    @Test
    fun alsoAfterARunWhichCouldNotReachTheServerOrFailed() {
        val minute = 60_000L
        fun state(result: SensorResult?, asked: Long = 0) = SensorState(
            true, 60, mapOf(PhoneSensor.BATTERY_LEVEL to true), null, null, null, result, hour,
            foregroundAt = asked, heard = Moment(hour),
        )
        for (result in listOf(SensorResult.NO_CONNECTION, SensorResult.FAILED)) {
            assertTrue(result.name, ForegroundRun.due(state(result), false, hour + 15 * minute))
            // not right after the failure, and not at every opening while it stays so
            assertFalse(result.name, ForegroundRun.due(state(result), false, hour + 14 * minute))
            assertFalse(result.name, ForegroundRun.due(state(result, asked = 2 * hour), false, 2 * hour + minute))
        }
        assertFalse(ForegroundRun.due(state(SensorResult.OK), false, hour + 15 * minute))
        assertFalse(ForegroundRun.due(state(SensorResult.SIGN_IN), false, hour + 15 * minute))
    }

    @Test
    fun notWhilePremiumIsPaused() {
        for (sensor in listOf(PhoneSensor.LIGHT, PhoneSensor.AIR_PRESSURE, PhoneSensor.PROXIMITY, PhoneSensor.FOLD_STATE,
            PhoneSensor.STEPS)) {
            assertEquals(sensor.name, !sensor.premium, ForegroundRun.due(state(sensor = sensor), true, hour))
        }
    }

    @Test
    fun atMostEveryQuarterOrTheIntervalWhenShorter() {
        val minute = 60_000L
        assertFalse(ForegroundRun.due(state(asked = hour), false, hour + 14 * minute))
        assertTrue(ForegroundRun.due(state(asked = hour), false, hour + 15 * minute))
        assertFalse(ForegroundRun.due(state(interval = 5, asked = hour), false, hour + 4 * minute))
        assertTrue(ForegroundRun.due(state(interval = 5, asked = hour), false, hour + 5 * minute))
        // the clock was set back
        assertTrue(ForegroundRun.due(state(asked = 2 * hour), false, hour))
    }
}
