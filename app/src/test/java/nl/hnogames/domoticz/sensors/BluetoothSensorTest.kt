package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionRegistry
import nl.hnogames.domoticz.sensors.source.BluetoothCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothSensorTest {
    @Test
    fun aDeviceInSeveralProfilesCountsOnce() {
        val answers = mapOf(1 to listOf("a", "b"), 2 to listOf("a"))
        assertEquals(3, BluetoothCount.of(setOf(1, 2), answers, listOf("b", "c")))
        assertEquals(0, BluetoothCount.of(emptySet(), emptyMap(), emptyList()))
    }

    @Test
    fun aMissingAnswerOfANeededProfileGivesNoNumber() {
        assertNull(BluetoothCount.of(setOf(1, 2), mapOf(1 to listOf("a")), emptyList()))
        // one which is not needed may stay silent
        assertEquals(1, BluetoothCount.of(setOf(1), mapOf(1 to listOf("a")), emptyList()))
    }

    @Test
    fun theCountAsksForNearbyDevicesFromAndroid12Only() {
        for (sdk in 26..37) {
            val spec = PermissionRegistry.specFor(Feature.SENSOR_BLUETOOTH, sdk)
            assertEquals(if (sdk >= 31) listOf(PermissionRegistry.BT_CONNECT) else emptyList(), spec.requiredForeground)
            assertNull(spec.background)
        }
        assertEquals(Feature.SENSOR_BLUETOOTH, PhoneSensor.BLUETOOTH_DEVICES.feature)
        assertNull(PhoneSensor.BEACON_SCANNING.feature)
    }

    @Test
    fun aChangeAsksForARunOnlyWhileTheSensorIsSent() {
        val sensor = PhoneSensor.BLUETOOTH_DEVICES
        fun state(on: Boolean, chosen: Boolean) =
            SensorState(on, 15, mapOf(sensor to chosen), null, null, null, null, 0)
        assertTrue(SensorEvent.sends(state(on = true, chosen = true), sensor, paused = false))
        assertFalse(SensorEvent.sends(state(on = true, chosen = true), sensor, paused = true))
        assertFalse(SensorEvent.sends(state(on = false, chosen = true), sensor, paused = false))
        assertFalse(SensorEvent.sends(state(on = true, chosen = false), sensor, paused = false))
        assertFalse(SensorEvent.sends(null, sensor, paused = false))
    }
}
