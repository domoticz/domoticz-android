package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionRegistry
import nl.hnogames.domoticz.sensors.source.NetworkMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementSensorTest {
    @Test
    fun theStepCountIsAWholeNumber() {
        fun told(count: Float) =
            NetworkMapping.steps(count)?.let { SensorEncoder.encode(PhoneSensor.STEPS, it) }?.svalue
        assertEquals("1234", told(1234f))
        assertEquals("0", told(0f))
        assertNull(told(-1f))
        assertNull(told(Float.NaN))
    }

    @Test
    fun stepsAreSentPerFiftyAndAtOnceAfterARestart() {
        fun due(old: String, new: String) =
            SendPlan.due(PhoneSensor.STEPS, Sent(0, old, 0), SensorValue(0, new), 1)
        assertNull(due("100", "149"))
        assertEquals(SendPlan.Due.CHANGED, due("100", "150"))
        // lower than before, however little: the phone was restarted
        assertEquals(SendPlan.Due.CHANGED, due("30", "2"))
    }

    @Test
    fun theActivityPermissionIsOnlyAskedFromAndroid10() {
        for (sdk in 26..37) {
            val spec = PermissionRegistry.specFor(Feature.SENSOR_ACTIVITY, sdk)
            assertEquals(if (sdk >= 29) listOf(PermissionRegistry.ACTIVITY) else emptyList(), spec.requiredForeground)
            assertNull(spec.background)
        }
        PhoneSensor.values().filter { it.feature == Feature.SENSOR_ACTIVITY }.forEach {
            assertTrue(it.name, it.premium && !it.defaultOn && it.minApi >= 29)
        }
    }
}
