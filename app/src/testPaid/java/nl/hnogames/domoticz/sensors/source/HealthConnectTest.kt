package nl.hnogames.domoticz.sensors.source

import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Volume
import nl.hnogames.domoticz.sensors.HealthKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HealthConnectTest {
    private fun number(kind: HealthKind, total: Any?) = HealthConnect.number(kind, total)

    @Test
    fun aTotalIsInTheUnitOfItsSensor() {
        assertEquals(1.5, number(HealthKind.DISTANCE, Length.meters(1500.0))!!, 1e-9)
        assertEquals(1500.0, number(HealthKind.ELEVATION, Length.meters(1500.0))!!, 1e-9)
        assertEquals(2.5, number(HealthKind.TOTAL_CALORIES, Energy.calories(2500.0))!!, 1e-9)
        assertEquals(0.25, number(HealthKind.HYDRATION, Volume.milliliters(250.0))!!, 1e-9)
        assertEquals(12.0, number(HealthKind.STEPS, 12L)!!, 0.0)
        assertEquals(2.5, number(HealthKind.FLOORS, 2.5)!!, 0.0)
        assertNull(number(HealthKind.STEPS, null))
    }
}
