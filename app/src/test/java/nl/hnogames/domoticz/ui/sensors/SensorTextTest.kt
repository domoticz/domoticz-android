package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SensorTextTest {
    @Test
    fun aChargeTimeWhichIsNotKnownReadsAsUnknown() {
        assertEquals(R.string.unknown, SensorText.words(PhoneSensor.CHARGE_TIME_LEFT, SensorValue(0, "-1")))
        assertNull(SensorText.words(PhoneSensor.CHARGE_TIME_LEFT, SensorValue(0, "0")))
        assertNull(SensorText.words(PhoneSensor.CHARGE_TIME_LEFT, SensorValue(0, "12")))
        // below zero is a true number elsewhere
        assertNull(SensorText.words(PhoneSensor.WIFI_SIGNAL, SensorValue(0, "-1")))
    }

    /** [SensorText.value] needs a Context, which a test on the JVM has not. */
    @Test
    fun aShownValueUsesTheWords() {
        val text = File("src/main/java/nl/hnogames/domoticz/ui/sensors/SensorText.kt").readText()
        val value = text.substringAfter("fun value(").substringBefore("private fun formatted(")
        assertTrue("words(sensor, value)?.let(context::getString) ?: formatted(context, sensor, value)" in value)
    }
}
