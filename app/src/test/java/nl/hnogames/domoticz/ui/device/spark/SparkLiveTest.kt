package nl.hnogames.domoticz.ui.device.spark

import nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SparkLiveTest {
    @Test
    fun temperatureDeviceGivesItsTemperature() {
        val d = sensor(type = "Temp", subType = "LaCrosse TX3", data = "21.5 C") { put("Temp", 21.5) }
        assertEquals(21.5f, SparkLive.valueOf(d, "temp")!!, 0f)
    }

    @Test
    fun thermostatGivesItsSetpoint() {
        val d = sensor(type = "Thermostat", subType = "SetPoint", data = "19.0") { put("SetPoint", "19.0") }
        assertEquals(19f, SparkLive.valueOf(d, "temp")!!, 0f)
    }

    @Test
    fun percentageReadsTheLeadingNumber() {
        assertEquals(45.5f, SparkLive.leadingNumber("45.5 %")!!, 0f)
        assertEquals(-3f, SparkLive.leadingNumber(" -3 dB")!!, 0f)
        assertNull(SparkLive.leadingNumber("n/a"))
        val d = sensor(type = "General", subType = "Percentage", data = "12 %")
        assertEquals(12f, SparkLive.valueOf(d, "Percentage")!!, 0f)
    }

    @Test
    fun luxGivesItsLeadingNumber() {
        val d = sensor(type = "Lux", subType = "Lux", data = "123 Lux", typeImg = "lux")
        assertEquals(123f, SparkLive.valueOf(d, "counter")!!, 0f)
    }

    @Test
    fun metersAndWeatherGiveNoLiveValue() {
        val d = sensor(type = "Rain", subType = "Rain1", data = "5 mm")
        assertNull(SparkLive.valueOf(d, "rain"))
        assertNull(SparkLive.valueOf(d, "counter"))
    }
}
