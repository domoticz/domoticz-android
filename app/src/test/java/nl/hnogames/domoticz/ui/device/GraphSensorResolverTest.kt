package nl.hnogames.domoticz.ui.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GraphSensorResolverTest {
    @Test
    fun utilityGraphMatchesUtilitiesJava() {
        // expected values are what fragments/Utilities.java onLogClick computes for each sub type
        val expected = linkedMapOf(
            "Electric" to "counter", "kWh" to "counter", "Gas" to "counter", "Energy" to "counter",
            "Voltcraft" to "counter", "Voltage" to "counter", "SetPoint" to "temp", "Lux" to "counter",
            "BWR102" to "counter", "Sound Level" to "counter", "Moisture" to "counter", "Managed Counter" to "counter",
            "Pressure" to "counter", "Custom Sensor" to "Percentage", "YouLess counter" to "counter",
            "Percentage" to "Percentage", "Text" to "Text", "Alert" to "Alert", "Current" to "Current",
            "Visibility" to "Visibility", "RFXMeter counter" to "counter", "Counter Incremental" to "counter",
            "kWh Electric" to "counter", "" to ""
        )
        for ((sub, graph) in expected) assertEquals(sub, graph, GraphSensorResolver.forUtilityGraph(sub).type)
    }

    @Test
    fun utilityGraphStepsAreOneOnlyForExactGas() {
        assertEquals(1, GraphSensorResolver.forUtilityGraph("Gas").steps)
        assertEquals(2, GraphSensorResolver.forUtilityGraph("Electric").steps)
        assertEquals(2, GraphSensorResolver.forUtilityGraph("Gas Meter").steps)
        assertEquals(2, GraphSensorResolver.forUtilityGraph("kWh").steps)
    }

    @Test
    fun sparklineSensors() {
        fun s(type: String?, sub: String?) = GraphSensorResolver.forSparkline(type, sub)
        assertEquals("temp", s("Temp", "LaCrosse TX3"))
        assertEquals("temp", s("Humidity", "LaCrosse TX3"))
        assertEquals("temp", s("Temp + Humidity", "THGN122"))
        assertEquals("temp", s("Temp + Humidity + Baro", "THB1"))
        assertEquals("temp", s("Heating", "Zone"))
        assertEquals("temp", s("Thermostat", "SetPoint"))
        assertEquals("rain", s("Rain", "Rain1"))
        assertEquals("wind", s("Wind", "WTGR800"))
        assertEquals("uv", s("UV", "UV1"))
        assertEquals("Percentage", s("General", "Percentage"))
        assertEquals("Percentage", s("General", "Custom Sensor"))
        for (counter in listOf(
            "P1 Smart Meter" to "Energy", "P1 Smart Meter" to "Gas", "RFXMeter" to "RFXMeter counter",
            "Usage" to "Electric", "Lux" to "Lux", "General" to "kWh", "General" to "Voltage", "General" to "Pressure",
            "Energy" to "CM119", "Current" to "CM113"
        )) assertEquals(counter.toString(), "counter", s(counter.first, counter.second))
    }

    @Test
    fun noSparklineForSwitchesTextAndAlerts() {
        fun s(type: String?, sub: String?) = GraphSensorResolver.forSparkline(type, sub)
        assertNull(s("Light/Switch", "Switch"))
        assertNull(s("Lighting 2", "AC"))
        assertNull(s("Scene", null))
        assertNull(s("Group", null))
        assertNull(s("Security", "Security Panel"))
        assertNull(s("General", "Text"))
        assertNull(s("General", "Alert"))
        assertNull(s(null, null))
    }

    @Test
    fun sparklineForWeatherLikeGeneralDevices() {
        assertEquals("counter", GraphSensorResolver.forSparkline("General", "Visibility"))
        assertEquals("temp", GraphSensorResolver.forSparkline("General", "Barometer"))
    }

    @Test
    fun weatherGraphMatchesWeatherJava() {
        fun w(img: String?, sub: String?) = GraphSensorResolver.forWeatherGraph(img, sub)
        assertEquals("temp", w("Temperature", "LaCrosse TX3"))
        assertEquals("temp", w("temperature", null))
        assertEquals("counter", w("Visibility", "Visibility"))
        assertEquals("temp", w("barometer", "Barometer"))
        assertEquals("temp", w("Visibility", "Barometer"))
        assertEquals("rain", w("Rain", "Rain1"))
        assertEquals("wind", w("WIND", "WTGR800"))
        assertEquals("uv", w("uv", "UV1"))
        assertEquals("", w(null, null))
    }
}
