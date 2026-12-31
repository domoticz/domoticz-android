package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.HealthGroup
import nl.hnogames.domoticz.sensors.PhoneSensor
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

    @Test
    fun theNoteOfTheAwakeTimeIsItsOwn() {
        assertEquals(R.string.sensors_note_last_awake, SensorUi.of(PhoneSensor.LAST_AWAKE_TIME).note)
        assertEquals(R.string.sensors_note_last_sleep_stage, SensorUi.of(PhoneSensor.LAST_DEEP_SLEEP).note)
    }
}
