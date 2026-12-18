package nl.hnogames.domoticz.ui.graph

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class GraphUnitsTest {
    private fun s(id: String, unit: String = "") =
        ChartSeries(id, unit, AxisHint.LEFT, SeriesStyle.LINE, longArrayOf(0, 1), doubleArrayOf(1.0, 2.0))

    private fun units(list: List<ChartSeries>) = list.associate { it.id to it.unit }

    @Test
    fun suffixAfterNumber() {
        assertEquals("Watt", GraphUnits.suffix("432 Watt"))
        assertEquals("kWh", GraphUnits.suffix("1.234 kWh"))
        assertEquals("kWh", GraphUnits.suffix("12,5 kWh"))
        assertEquals("", GraphUnits.suffix("432"))
        assertEquals("", GraphUnits.suffix("Watt"))
        assertEquals("", GraphUnits.suffix(null))
        assertEquals("m3", GraphUnits.suffix("-3 m3"))
    }

    @Test
    fun fillsFromDevice() {
        val json = JSONObject("""{"Usage":"432 Watt","CounterToday":"1.234 kWh","Counter":"1234.5 kWh"}""")
        val out = units(GraphUnits.fill(listOf(s("usage"), s("value"), s("counter")), "counter", json))
        assertEquals("Watt", out["usage"])
        assertEquals("kWh", out["value"])
        assertEquals("kWh", out["counter"])
    }

    @Test
    fun valueUnitsOtherwise() {
        val json = JSONObject("""{"ValueUnits":"l/min"}""")
        val out = units(GraphUnits.fill(listOf(s("value"), s("speed")), "Waterflow", json))
        assertEquals("l/min", out["value"])
        assertEquals("l/min", out["speed"])
    }

    @Test
    fun legacyKwhOnlyForCounter() {
        assertEquals("kWh", units(GraphUnits.fill(listOf(s("value"), s("usage")), "counter", null))["value"])
        assertEquals("kWh", units(GraphUnits.fill(listOf(s("value"), s("usage")), "counter", JSONObject()))["usage"])
        assertEquals("", units(GraphUnits.fill(listOf(s("value")), "Waterflow", null))["value"])
    }

    @Test
    fun knownUnitsStay() {
        val json = JSONObject("""{"ValueUnits":"x","CounterToday":"1 kWh"}""")
        val list = listOf(s("temp", "°C"), s("value", "%"))
        assertSame(list, GraphUnits.fill(list, "counter", json))
        val mixed = GraphUnits.fill(listOf(s("temp", "°C"), s("value")), "counter", json)
        assertEquals("°C", mixed[0].unit)
        assertEquals("kWh", mixed[1].unit)
    }

    @Test
    fun windSpeedUnit() {
        assertEquals("km/h", units(GraphUnits.fill(listOf(s("speed")), "wind", null, "km/h"))["speed"])
        assertEquals("m/s", units(GraphUnits.fill(listOf(s("speed")), "wind", null, ""))["speed"])
        assertEquals("m/s", units(GraphUnits.fill(listOf(s("speed")), "wind", JSONObject(), null))["speed"])
        // a unit the mapper or the device tells wins; another sensor gets no wind unit
        assertEquals("kn", units(GraphUnits.fill(listOf(s("speed", "kn")), "wind", null, "km/h"))["speed"])
        assertEquals("", units(GraphUnits.fill(listOf(s("speed")), "temp", null, "km/h"))["speed"])
    }
}
