package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetCacheTest {
    private val labels = WidgetLabels(
        battery = { "Battery $it%" },
        signal = { "Signal $it" },
        updated = { "Updated: $it" },
        unknown = "Unknown",
        labelSource = DeviceFixtures.FakeLabels
    )

    private fun roundTrip(device: DevicesInfo): DevicesInfo {
        val json = WidgetCache.cacheJson(device)
        assertNotNull(json)
        return WidgetCache.deviceFrom(json, isScene = false)!!
    }

    private fun assertSameContent(device: DevicesInfo) {
        assertEquals(WidgetContent.of(device, labels), WidgetContent.of(roundTrip(device), labels))
    }

    @Test
    fun switchRoundTrips() = assertSameContent(DeviceFixtures.device(name = "Lamp", status = "On"))

    @Test
    fun dimmerWithLastUpdateRoundTrips() = assertSameContent(
        DeviceFixtures.device(switchTypeVal = 7, status = "Set Level: 40 %", data = "Set Level: 40 %") {
            put("Level", 40)
            put("LastUpdate", "2026-12-01 10:11:12")
            put("BatteryLevel", 80)
        }
    )

    @Test
    fun sensorsRoundTrip() {
        assertSameContent(DeviceFixtures.sensor())
        assertSameContent(DeviceFixtures.sensor(type = "Wind", subType = "WTGR800", data = "x") {
            put("Direction", "270")
            put("DirectionStr", "W")
        })
        assertSameContent(DeviceFixtures.sensor(type = "P1 Smart Meter", subType = "Energy", data = "x") {
            put("Usage", "1500 Watt")
            put("UsageDeliv", "400 Watt")
            put("CounterToday", "3.5 kWh")
        })
    }

    @Test
    fun cacheIsTheRawDeviceJson() {
        val json = WidgetCache.cacheJson(DeviceFixtures.device(idx = 42, name = "Raw"))!!
        assertEquals("Raw", JSONObject(json).getString("Name"))
        assertEquals("42", JSONObject(json).getString("idx"))
    }

    @Test
    fun sceneRoundTripsThroughItsOwnJson() {
        val scene = DeviceFixtures.scene(type = "Group", status = "On", idx = 9)
        val direct = WidgetCache.sceneToDevice(scene)
        val rebuilt = WidgetCache.deviceFrom(WidgetCache.cacheJson(scene), isScene = true)!!
        assertEquals(WidgetContent.of(direct, labels), WidgetContent.of(rebuilt, labels))
    }

    @Test
    fun sceneToDeviceCopiesTheFieldsTheWidgetShows() {
        val scene = DeviceFixtures.scene(type = "Scene", status = "Off", idx = 5)
        val device = WidgetCache.sceneToDevice(scene)
        assertEquals(5, device.idx)
        assertEquals(scene.name, device.name)
        assertEquals(scene.statusInString, device.status)
        assertEquals("Scene", device.type)
        assertEquals("scene", device.typeImg)
        assertEquals(scene.lastUpdate, device.lastUpdate)

        val group = WidgetCache.sceneToDevice(DeviceFixtures.scene(type = "Group", idx = 6))
        assertEquals("Group", group.type)
        assertEquals("group", group.typeImg)
    }

    @Test
    fun unreadableOrMissingCacheGivesNull() {
        assertNull(WidgetCache.deviceFrom(null, false))
        assertNull(WidgetCache.deviceFrom("", false))
        assertNull(WidgetCache.deviceFrom("not json", false))
        assertNull(WidgetCache.deviceFrom("not json", true))
    }
}
