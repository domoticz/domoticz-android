package nl.hnogames.domoticz.permissions

import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionReconcilerTest {
    @Test
    fun shouldRestart_truthTable() {
        for (was in listOf(null, false, true)) for (usable in listOf(false, true)) for (enabled in listOf(false, true)) {
            val expected = was == false && usable && enabled
            assertEquals("was=$was usable=$usable enabled=$enabled", expected, shouldRestart(was, usable, enabled))
        }
    }

    @Test
    fun routineKindsRestWhilePremiumHasEnded() {
        val resting = Feature.values().filter { restsWithPremium(it, true) }
        assertEquals(
            listOf(Feature.GEOFENCE, Feature.WIFI_TRIGGER, Feature.BLUETOOTH_TRIGGER, Feature.BEACON,
                Feature.QR_SCAN, Feature.SPEECH, Feature.SENSOR_LOCATION).toSet(),
            resting.toSet(),
        )
        assertEquals(emptyList<Feature>(), Feature.values().filter { restsWithPremium(it, false) })
    }

    @Test
    fun aSensorFeatureIsInUseWhileSendingIsOnAndOneOfItsSensorsIsChosen() {
        // stands for a location sensor
        val sensor = PhoneSensor.BATTERY_LEVEL
        fun inUse(state: SensorState?) = anySensorNeeds(Feature.SENSOR_LOCATION, state) {
            if (it == sensor) Feature.SENSOR_LOCATION else null
        }
        fun state(on: Boolean, chosen: Boolean) =
            SensorState(on, 15, mapOf(sensor to chosen), null, null, null, null, 0)
        assertTrue(inUse(state(on = true, chosen = true)))
        assertFalse(inUse(state(on = false, chosen = true)))
        assertFalse(inUse(state(on = true, chosen = false)))
        assertFalse(inUse(null))
    }

    @Test
    fun shouldRestart_namedCases() {
        assertEquals(false, shouldRestart(null, true, true))
        assertEquals(true, shouldRestart(false, true, true))
        assertEquals(false, shouldRestart(false, true, false))
        assertEquals(false, shouldRestart(true, true, true))
        assertEquals(false, shouldRestart(false, false, true))
    }

    @Test
    fun theSensorLocationRowIsOnlyThereWhileALocationSensorIsOn() {
        assertFalse(hasRow(Feature.SENSOR_LOCATION, false))
        assertTrue(hasRow(Feature.SENSOR_LOCATION, true))
        assertTrue(hasRow(Feature.GEOFENCE, false))
    }
}
