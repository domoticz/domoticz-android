package nl.hnogames.domoticz.ui.device.range

import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeBarsTest {
    private val lamp = "{\"b\":91,\"cw\":0,\"g\":101,\"m\":3,\"r\":254,\"t\":0,\"ww\":0}"
    private val flat = "[{\"from\":0,\"to\":25,\"color\":\"#66bb6a\"},{\"from\":25,\"to\":30,\"color\":\"#F00\"}]"

    private fun fixture(): Map<String, JSONObject> {
        val text = javaClass.getResourceAsStream("/devices/getdevices_ranges.json")!!.bufferedReader().readText()
        val result = JSONObject(text).getJSONArray("result")
        return (0 until result.length()).associate { result.getJSONObject(it).getString("Name") to result.getJSONObject(it) }
    }

    private fun bar(name: String, family: DeviceFamily = DeviceFamily.SENSOR): RangeBar? = RangeBars.of(family, fixture().getValue(name))

    @Test
    fun aLampColourHasNoRanges() {
        assertTrue(RangeBars.parse(lamp, "temp").isEmpty())
        assertTrue(RangeBars.parse(JSONObject(lamp), "data").isEmpty())
        assertTrue(RangeBars.parse(JSONObject(lamp), null).isEmpty())
    }

    @Test
    fun aMissingKeyOrMalformedInputHasNoRanges() {
        assertTrue(RangeBars.parse("{\"temp\":[{\"from\":0,\"to\":1}]}", "hum").isEmpty())
        assertTrue(RangeBars.parse("{\"temp\":[{\"from\":0,\"to\":1}]}", null).isEmpty())
        for (bad in listOf("", "  ", "garbage", "{", "[1,2", "[1,\"a\",null]", "{\"temp\":5}", "[{\"from\":\"x\",\"to\":1}]")) {
            assertTrue(bad, RangeBars.parse(bad, "temp").isEmpty())
        }
        assertTrue(RangeBars.parse(null, "temp").isEmpty())
        assertTrue(RangeBars.parse(42, "temp").isEmpty())
    }

    @Test
    fun aStringAndAnArrayGiveTheSameRanges() {
        val a = RangeBars.parse(flat, null)
        assertEquals(a, RangeBars.parse(JSONArray(flat), null))
        assertEquals(listOf(RangeStop(0.0, 25.0, 0xFF66BB6A.toInt()), RangeStop(25.0, 30.0, 0xFFFF0000.toInt())), a)
        val keyed = "{\"temp\":$flat}"
        assertEquals(a, RangeBars.parse(keyed, "temp"))
        assertEquals(a, RangeBars.parse(JSONObject(keyed), "temp"))
    }

    @Test
    fun zeroWidthRangesAreDroppedAndTheDefaultColourIsUsed() {
        val r = RangeBars.parse("[{\"from\":1,\"to\":1,\"color\":\"#000000\"},{\"from\":1,\"to\":2},{\"from\":2,\"to\":3,\"color\":\"nope\"}]", null)
        assertEquals(listOf(RangeStop(1.0, 2.0, 0xFF66BB6A.toInt()), RangeStop(2.0, 3.0, 0xFF66BB6A.toInt())), r)
    }

    @Test
    fun descendingOrderIsKept() {
        val r = RangeBars.parse("[{\"from\":100,\"to\":75},{\"from\":75,\"to\":0}]", null)
        assertEquals(listOf(100.0, 75.0), r.map { it.from })
        assertEquals(listOf(75.0, 0.0), r.map { it.to })
    }

    @Test
    fun hexColours() {
        assertEquals(0xFF112233.toInt(), RangeBars.parseHex("#123"))
        assertEquals(0xFFDF2D3A.toInt(), RangeBars.parseHex("#df2d3A"))
        assertNull(RangeBars.parseHex("#12"))
        assertNull(RangeBars.parseHex("#gggggg"))
        assertNull(RangeBars.parseHex(null))
    }

    @Test
    fun keys() {
        fun key(vararg f: String) = RangeBars.keyFor(JSONObject().apply { f.forEach { put(it, 1) } })
        assertEquals("temp", key("Temp", "Humidity"))
        assertEquals("hum", key("Humidity", "Barometer"))
        assertEquals("speed", key("Speed"))
        assertEquals("rain", key("Rain"))
        assertEquals("baro", key("Barometer"))
        assertEquals("uvi", key("UVI"))
        assertEquals("data", key())
    }

    @Test
    fun valuesOfTheFixture() {
        val expected = mapOf(
            "Setpoint" to 15.0, "Battery" to 64.55, "Temperature" to 51.5, "Outdoor weather" to 8.7, "Smart meter" to 432.0,
            "Gas meter" to 0.027, "Rain" to 0.0, "Visibility" to 10.0, "Water counter" to 30.0, "Energy" to 7.0, "Power" to 15.0,
            "Grid power" to 0.0, "State of charge" to 100.0, "Lux" to 123.0
        )
        for ((name, v) in expected) {
            val family = if (name == "Setpoint") DeviceFamily.THERMOSTAT else DeviceFamily.SENSOR
            val b = bar(name, family)
            assertNotNull(name, b)
            assertEquals(name, v, b!!.value!!, 1e-9)
        }
    }

    @Test
    fun theRangeCountsOfTheFixture() {
        assertEquals(2, bar("Setpoint", DeviceFamily.THERMOSTAT)!!.ranges.size)
        assertEquals(4, bar("Battery")!!.ranges.size)
        assertEquals(4, bar("Outdoor weather")!!.ranges.size)
        assertEquals(1, bar("Rain")!!.ranges.size)
    }

    @Test
    fun aLampOrASwitchFamilyNeverGetsABar() {
        val json = fixture().getValue("Temperature")
        for (f in listOf(DeviceFamily.COLOR_LIGHT, DeviceFamily.DIMMER, DeviceFamily.TOGGLE, DeviceFamily.TEXT, DeviceFamily.BINARY_SENSOR)) {
            assertNull(f.name, RangeBars.of(f, json))
        }
        assertNull(bar("Colour lamp"))
        assertNull(bar("Colour lamp", DeviceFamily.COLOR_LIGHT))
    }

    @Test
    fun alertAndTextGetNoBar() {
        val j = JSONObject(fixture().getValue("Lux").toString()).put("SubType", "Alert")
        assertNull(RangeBars.of(DeviceFamily.SENSOR, j))
        assertNull(RangeBars.of(DeviceFamily.SENSOR, JSONObject(j.toString()).put("SubType", "Text")))
    }

    @Test
    fun leadingNumbers() {
        assertEquals(12.5, RangeBars.leadingNumber("12,5")!!, 0.0)
        assertEquals(-4.5, RangeBars.leadingNumber("-4.5 C")!!, 0.0)
        assertEquals(1500.0, RangeBars.leadingNumber("1.5e3 W")!!, 0.0)
        assertNull(RangeBars.leadingNumber(null))
        assertNull(RangeBars.leadingNumber(""))
        assertNull(RangeBars.leadingNumber("Off"))
    }

    @Test
    fun aNegativeTemperatureAndEmptyData() {
        val temp = JSONObject("{\"Type\":\"Temp\",\"Temp\":-3.5,\"Data\":\"-3.5 C\"}")
        assertEquals(-3.5, RangeBars.valueFor(temp, false, "temp")!!, 0.0)
        assertNull(RangeBars.valueFor(JSONObject("{\"Type\":\"Lux\"}"), true, null))
        assertNull(RangeBars.valueFor(JSONObject("{\"Type\":\"Lux\",\"Data\":\"\"}"), true, null))
        assertNull(RangeBars.valueFor(JSONObject("{\"Type\":\"Lux\",\"Data\":null}"), false, "data"))
    }

    @Test
    fun theDeliveryIsSubtractedForAP1Meter() {
        val j = JSONObject("{\"Type\":\"P1 Smart Meter\",\"SubType\":\"Energy\",\"Usage\":\"100 Watt\",\"UsageDeliv\":\"30 Watt\"}")
        assertEquals(70.0, RangeBars.valueFor(j, true, null)!!, 0.0)
    }
}
