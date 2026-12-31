package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.HealthGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthWarningTextTest {
    @Test
    fun theWarningOfEachGroupNamesItsData() {
        assertEquals(R.string.sensors_health_data_activity, healthData(HealthGroup.ACTIVITY))
        assertEquals(R.string.sensors_health_data_sleep, healthData(HealthGroup.SLEEP))
        assertEquals(R.string.sensors_health_data_body, healthData(HealthGroup.BODY))
        assertEquals(R.string.sensors_health_data_medical, healthData(HealthGroup.MEDICAL))
    }
}
