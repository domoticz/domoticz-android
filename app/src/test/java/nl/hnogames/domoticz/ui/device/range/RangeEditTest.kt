package nl.hnogames.domoticz.ui.device.range

import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeEditTest {
    private val fixture: Map<String, JSONObject> by lazy {
        val text = javaClass.getResourceAsStream("/devices/getdevices_ranges.json")!!.bufferedReader().readText()
        val result = JSONObject(text).getJSONArray("result")
        (0 until result.length()).associate { result.getJSONObject(it).getString("Name") to result.getJSONObject(it) }
    }

    private fun familyOf(name: String) = if (name == "Setpoint") DeviceFamily.THERMOSTAT else DeviceFamily.SENSOR
    private fun colorOf(name: String) = fixture.getValue(name).get("Color").toString()
    private val lamp = "{\"b\":91,\"m\":3,\"r\":254}"
    private val stops = listOf(RangeStop(0.0, 25.5, 0xFF66BB6A.toInt()), RangeStop(25.5, 30.0, 0xFFFF0000.toInt()))

    @Test
    fun roundTripOfEveryFixtureDeviceWithRanges() {
        for (name in fixture.keys) {
            val json = fixture.getValue(name)
            val format = RangeBars.editFormat(familyOf(name), json) ?: continue
            val key = (format as? RangeFormat.Keyed)?.key
            val orig = colorOf(name)
            val ranges = RangeBars.parse(orig, key)
            val out = RangeBars.serialize(orig, key, ranges)
            assertEquals(name, ranges, RangeBars.parse(out, key))
        }
    }

    @Test
    fun otherKeysAreKept() {
        val orig = JSONObject(colorOf("Outdoor weather"))
            .put("hum", org.json.JSONArray("[{\"from\":0,\"to\":40,\"color\":\"#3a51bb\"}]"))
            .put("baro", org.json.JSONArray("[{\"from\":900,\"to\":1020,\"color\":\"#66bb6a\"}]")).toString()
        val out = RangeBars.serialize(orig, "temp", stops)!!
        assertEquals(stops, RangeBars.parse(out, "temp"))
        for (k in listOf("hum", "baro")) {
            assertEquals(RangeBars.parse(orig, k), RangeBars.parse(out, k))
        }
        assertTrue(RangeBars.parse(orig, "baro").isNotEmpty() && RangeBars.parse(orig, "hum").isNotEmpty())
        val removed = RangeBars.serialize(orig, "temp", emptyList())!!
        assertFalse(JSONObject(removed).has("temp"))
        assertTrue(JSONObject(removed).has("hum"))
    }

    @Test
    fun numbersAndColoursAreWrittenPlainly() {
        val one = RangeBars.serialize("", null, listOf(RangeStop(0.0, 5.0, 0xFF0A0B0C.toInt())))!!
        val o = org.json.JSONArray(one).getJSONObject(0)
        assertEquals("#0a0b0c", o.getString("color"))
        assertEquals("0", o.get("from").toString())
        assertEquals("5", o.get("to").toString())
        val out = RangeBars.serialize(null, null, listOf(RangeStop(0.0, 5.0, 0xFFABCDEF.toInt())))!!
        assertFalse(out.contains("."))
        assertTrue(out.contains("#abcdef"))
        assertTrue(RangeBars.serialize(null, null, listOf(RangeStop(0.0, 2.5, 0xFF000000.toInt())))!!.contains("2.5"))
    }

    @Test
    fun clearing() {
        assertEquals("", RangeBars.serialize("{\"rain\":[{\"from\":2,\"to\":9}]}", "rain", emptyList()))
        assertEquals("", RangeBars.serialize(colorOf("Rain"), "rain", emptyList()))
        assertEquals("", RangeBars.serialize(colorOf("Lux"), null, emptyList()))
        assertEquals("", RangeBars.serialize("", "temp", emptyList()))
        assertEquals("", RangeBars.serialize(null, null, emptyList()))
    }

    @Test
    fun refusal() {
        assertNull(RangeBars.serialize(lamp, "temp", stops))
        assertNull(RangeBars.serialize(lamp, "data", emptyList()))
        assertNull(RangeBars.serialize(lamp, null, stops))
        for (bad in listOf("garbage", "{", "[1,2")) {
            assertNull(bad, RangeBars.serialize(bad, "temp", stops))
            assertNull(bad, RangeBars.serialize(bad, null, stops))
        }
        assertNull(RangeBars.serialize("[{\"from\":0,\"to\":1}]", "temp", stops))
        assertNull(RangeBars.serialize("{\"temp\":[]}", null, stops))
    }

    @Test
    fun editFormatMatchesTheStoredFormat() {
        for (name in fixture.keys) {
            val json = fixture.getValue(name)
            val f = RangeBars.editFormat(familyOf(name), json)
            if (name == "Colour lamp") { assertNull(f); continue }
            val color = colorOf(name)
            when {
                color.startsWith("[") -> assertEquals(name, RangeFormat.Flat, f)
                else -> assertEquals(name, RangeFormat.Keyed(RangeBars.keyFor(json)), f)
            }
        }
        assertEquals(RangeFormat.Keyed("data"), RangeBars.editFormat(DeviceFamily.SENSOR, fixture.getValue("Visibility")))
    }

    @Test
    fun editFormatRefusals() {
        val json = fixture.getValue("Temperature")
        assertNull(RangeBars.editFormat(DeviceFamily.DIMMER, json))
        assertNull(RangeBars.editFormat(DeviceFamily.TEXT, json))
        assertNull(RangeBars.editFormat(DeviceFamily.SENSOR, JSONObject(json.toString()).put("SubType", "Alert")))
        assertNull(RangeBars.editFormat(DeviceFamily.SENSOR, JSONObject(json.toString()).put("SubType", "Text")))
        assertNull(RangeBars.editFormat(DeviceFamily.SENSOR, JSONObject(json.toString()).apply { remove("Color") }))
        assertNull(RangeBars.editFormat(DeviceFamily.SENSOR, JSONObject(json.toString()).put("Color", lamp)))
    }

    @Test
    fun editFormatOfAnEmptyColor() {
        val temp = JSONObject(fixture.getValue("Temperature").toString()).put("Color", "")
        assertEquals(RangeFormat.Keyed("temp"), RangeBars.editFormat(DeviceFamily.SENSOR, temp))
        val lux = JSONObject(fixture.getValue("Lux").toString()).put("Color", "")
        assertEquals(RangeFormat.Flat, RangeBars.editFormat(DeviceFamily.SENSOR, lux))
        val dir = JSONObject(lux.toString()).put("Direction", 90)
        assertEquals(RangeFormat.Keyed("data"), RangeBars.editFormat(DeviceFamily.SENSOR, dir))
    }

    @Test
    fun editKeys() {
        assertEquals(listOf("temp", "hum", "baro"), RangeBars.editKeys(fixture.getValue("Outdoor weather")))
        assertEquals(listOf("temp"), RangeBars.editKeys(fixture.getValue("Temperature")))
        assertEquals(listOf("rain"), RangeBars.editKeys(fixture.getValue("Rain")))
        assertEquals(listOf("data"), RangeBars.editKeys(fixture.getValue("Visibility")))
        assertEquals(emptyList<String>(), RangeBars.editKeys(fixture.getValue("Colour lamp")))
        val j = JSONObject("{\"Speed\":1,\"UVI\":2,\"Color\":\"{\\\"rain\\\":[],\\\"data\\\":[]}\"}")
        assertEquals(listOf("speed", "rain", "uvi", "data"), RangeBars.editKeys(j))
    }

    private fun row(f: String, t: String) = RangeRow(f, t, 0xFF000000.toInt())

    @Test
    fun validatorAcceptsAndSorts() {
        val v = RangeValidator.validate(listOf(row("10", "20"), row("0", "10,5"))) as RangeValidation.Valid
        assertEquals(listOf(0.0, 10.0), v.stops.map { it.from })
        assertEquals(10.5, v.stops[0].to, 0.0)
        val d = RangeValidator.validate(listOf(row("0", "-10"), row("10", "0"))) as RangeValidation.Valid
        assertEquals(listOf(10.0, 0.0), d.stops.map { it.from })
        assertEquals(RangeValidation.Valid(emptyList()), RangeValidator.validate(emptyList()))
        assertTrue(RangeValidator.validate(listOf(row("0", "10"), row("5", "20"), row("30", "40"))) is RangeValidation.Valid)
    }

    @Test
    fun validatorRejects() {
        val i = RangeValidator.validate(listOf(row("x", "1"), row("1", "NaN"), row("1", "Infinity"), row("2", "2"), row("", "1"), row("0", "1"))) as RangeValidation.Invalid
        assertEquals(setOf(RangeError.FROM_INVALID), i.rowErrors[0])
        assertEquals(setOf(RangeError.TO_INVALID), i.rowErrors[1])
        assertEquals(setOf(RangeError.TO_INVALID), i.rowErrors[2])
        assertEquals(setOf(RangeError.FROM_EQUALS_TO), i.rowErrors[3])
        assertEquals(setOf(RangeError.FROM_INVALID), i.rowErrors[4])
        assertFalse(i.rowErrors.containsKey(5))
        assertFalse(i.mixedDirection)
        val m = RangeValidator.validate(listOf(row("0", "10"), row("20", "10"))) as RangeValidation.Invalid
        assertTrue(m.mixedDirection)
        assertTrue(m.rowErrors.isEmpty())
    }

    @Test
    fun editorState() {
        val s = RangeEditorState(listOf(RangeStop(0.0, 25.0, 0xFF111111.toInt())))
        assertFalse(s.dirty)
        s.add()
        assertTrue(s.dirty)
        assertEquals(RangeRow("25", "50", RangeEditorState.NEW_COLOR), s.rows[1])
        s.remove(1)
        assertFalse(s.dirty)
        s.update(0, row("0", "30"))
        assertTrue(s.dirty)
        s.update(0, RangeRow("0", "25", 0xFF111111.toInt()))
        assertFalse(s.dirty)
        s.update(0, row("0", "30"))
        assertEquals(listOf(RangeStop(0.0, 30.0, 0xFF000000.toInt())), (s.payload() as RangeValidation.Valid).stops)
        s.update(0, row("a", "30"))
        assertTrue(s.payload() is RangeValidation.Invalid)
        s.remove(5)
        assertEquals(1, s.rows.size)
    }

    @Test
    fun editorStateStartsEmptyAndClears() {
        val s = RangeEditorState(emptyList())
        s.add()
        assertEquals(RangeRow("0", "10", RangeEditorState.NEW_COLOR), s.rows[0])
        s.remove(0)
        assertFalse(s.dirty)
        assertEquals(RangeValidation.Valid(emptyList()), s.payload())
        val t = RangeEditorState(listOf(RangeStop(0.0, 1.0, 0)))
        t.remove(0)
        assertTrue(t.dirty)
        assertEquals(RangeValidation.Valid(emptyList()), t.payload())
    }

    @Test
    fun serializeRefusesNonFiniteStopsAndTheLampKey() {
        for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertNull(RangeBars.serialize("", null, listOf(RangeStop(bad, 1.0, 0xFF000000.toInt()))))
            assertNull(RangeBars.serialize("{}", "temp", listOf(RangeStop(0.0, bad, 0xFF000000.toInt()))))
        }
        assertNull(RangeBars.serialize("{}", "m", stops))
        assertNull(RangeBars.serialize("", "m", emptyList()))
    }

    @Test
    fun formatNumberIsSafeAndKeepsAllDigits() {
        assertEquals("", RangeBars.formatNumber(Double.NaN))
        assertEquals("", RangeBars.formatNumber(Double.POSITIVE_INFINITY))
        assertEquals("", RangeBars.formatNumber(Double.NEGATIVE_INFINITY))
        assertEquals("0.1234567890123", RangeBars.formatNumber(0.1234567890123))
        assertEquals("25.5", RangeBars.formatNumber(25.5))
        assertEquals("-3", RangeBars.formatNumber(-3.0))
        assertEquals("0.0000001", RangeBars.formatNumber(1e-7))
        assertEquals("1.1", RangeBars.formatNumber(1.1))
    }
}
