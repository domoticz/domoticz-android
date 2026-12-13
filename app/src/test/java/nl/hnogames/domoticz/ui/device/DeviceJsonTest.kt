package nl.hnogames.domoticz.ui.device

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun temperatureMapsLinearlyFromCoolToWarm() {
        // Domoticz t: 0 cold, 255 warm; the app's kelvin scale: 0 cool, 100 warm
        assertEquals(0, DeviceJson.lampKelvin(lamp("""{"m":2,"t":0}""")))
        assertEquals(50, DeviceJson.lampKelvin(lamp("""{"m":2,"t":128}""")))
        assertEquals(100, DeviceJson.lampKelvin(lamp("""{"m":2,"t":255}""")))
        assertEquals(78, DeviceJson.lampKelvin(lamp(JSONObject("""{"m":2,"t":200}"""))))
        assertEquals(100, DeviceJson.lampKelvin(lamp("""{"m":2,"t":999}""")))
    }

    @Test
    fun whiteModeIsNeutralAndOtherModesHaveNoKelvin() {
        assertEquals(50, DeviceJson.lampKelvin(lamp("""{"m":1}""")))
        assertNull(DeviceJson.lampKelvin(lamp("""{"m":3,"r":1,"g":2,"b":3}""")))
        assertNull(DeviceJson.lampKelvin(lamp("""{"m":4,"r":0,"g":0,"b":0,"cw":0,"ww":255}""")))
        assertNull(DeviceJson.lampKelvin(lamp("""{"m":2}""")))
        assertNull(DeviceJson.lampKelvin(lamp("""{"m":2,"t":null}""")))
        assertNull(DeviceJson.lampKelvin(lamp("not json")))
        assertNull(DeviceJson.lampKelvin(lamp(null)))
    }
}
