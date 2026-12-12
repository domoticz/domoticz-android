package nl.hnogames.domoticz.ui.device

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceJsonTest {
    private fun lamp(color: Any?) = JSONObject().apply { if (color != null) put("Color", color) }

    @Test
    fun colourTemperatureModeIsWhite() {
        assertTrue(DeviceJson.lampIsWhiteMode(lamp("""{"m":2,"t":200}""")))
        assertTrue(DeviceJson.lampIsWhiteMode(lamp(JSONObject("""{"m":2,"t":10}"""))))
    }

    @Test
    fun otherModesAndMissingColourAreNotWhite() {
        assertFalse(DeviceJson.lampIsWhiteMode(lamp("""{"m":3,"r":1,"g":2,"b":3}""")))
        assertFalse(DeviceJson.lampIsWhiteMode(lamp("""{"m":1}""")))
        assertFalse(DeviceJson.lampIsWhiteMode(lamp("""{"t":5}""")))
        assertFalse(DeviceJson.lampIsWhiteMode(lamp("not json")))
        assertFalse(DeviceJson.lampIsWhiteMode(lamp(null)))
    }
}
