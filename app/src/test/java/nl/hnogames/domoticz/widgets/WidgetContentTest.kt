package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.DeviceFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class WidgetContentTest {
    private val labels = WidgetLabels(
        battery = { "Battery $it%" },
        signal = { "Signal $it" },
        updated = { "Updated: $it" },
        unknown = "Unknown",
        labelSource = DeviceFixtures.FakeLabels,
        locale = Locale.US
    )

    private fun status(d: nl.hnogames.domoticzapi.Containers.DevicesInfo) = WidgetContent.status(d, labels)

    @Test
    fun p1UsageIsNetOfDelivery() {
        val d = DeviceFixtures.sensor(type = "P1 Smart Meter", subType = "Energy", data = "x") {
            put("Usage", "1500 Watt")
            put("UsageDeliv", "400 Watt")
            put("CounterToday", "3.5 kWh")
        }
        assertEquals("1100 W • 3.5 kWh", status(d))
    }

    @Test
    fun usageWithoutDeliveryAndBareCounterGetsKwh() {
        val d = DeviceFixtures.sensor(type = "Usage", subType = "Electric", data = "x") {
            put("Usage", "230 Watt")
            put("CounterToday", "1.25")
        }
        assertEquals("230 W • 1.25 kWh", status(d))
    }

    @Test
    fun unparsableUsageKeepsTheText() {
        val d = DeviceFixtures.sensor(type = "Usage", subType = "Electric", data = "x") { put("Usage", "12.5 Watt") }
        assertEquals("12.5 W", status(d))
    }

    @Test
    fun temperatureShowsData() {
        assertEquals("21.5 C", status(DeviceFixtures.sensor()))
    }

    @Test
    fun windShowsDirection() {
        val d = DeviceFixtures.sensor(type = "Wind", subType = "WTGR800", data = "x") {
            put("Direction", "270")
            put("DirectionStr", "W")
        }
        assertEquals("270 W", status(d))
    }

    @Test
    fun rainShowsTotalAndRate() {
        val d = DeviceFixtures.sensor(type = "Rain", subType = "RainByRate", data = "x") {
            put("Rain", "4.2")
            put("RainRate", "0.3")
        }
        assertEquals("4.2 • 0.3", status(d))
    }

    @Test
    fun counterGetsKwhOnlyWhenBareNumber() {
        val bare = DeviceFixtures.sensor(type = "General", subType = "Counter", data = "x") { put("CounterToday", "12") }
        assertEquals("12 kWh", status(bare))
        val water = DeviceFixtures.sensor(type = "General", subType = "Counter", data = "x") { put("CounterToday", "120 L") }
        assertEquals("120 L", status(water))
    }

    @Test
    fun selectorShowsLevelName() {
        val d = DeviceFixtures.device(switchTypeVal = 18, status = "Set Level: 20 %") {
            put("LevelNames", "Off|Low|Mid|High")
            put("LevelInt", 20)
        }
        assertEquals("Mid", status(d))
    }

    @Test
    fun selectorWithHiddenOffShiftsTheLevels() {
        val d = DeviceFixtures.device(switchTypeVal = 18, status = "Set Level: 10 %") {
            put("LevelNames", "Off|Low|Mid|High")
            put("LevelOffHidden", true)
            put("LevelInt", 10)
        }
        // (10 - 1) / 10 = 0 -> first name after the hidden Off
        assertEquals("Low", status(d))
        val d2 = DeviceFixtures.device(switchTypeVal = 18, status = "x") {
            put("LevelNames", "Off|Low|Mid|High")
            put("LevelOffHidden", true)
            put("LevelInt", 30)
        }
        assertEquals("High", status(d2))
    }

    @Test
    fun selectorLevelOutOfRangeFallsBackToData() {
        val d = DeviceFixtures.device(switchTypeVal = 18, status = "Set Level: 90 %") {
            put("LevelNames", "Off|Low")
            put("LevelInt", 90)
        }
        assertEquals("Set Level: 90 %", status(d))
    }

    @Test
    fun plainSwitchShowsStatusAndNothingGivesUnknown() {
        assertEquals("On", status(DeviceFixtures.device(status = "On")))
        assertEquals("Unknown", status(DeviceFixtures.device(status = null, data = null)))
    }

    @Test
    fun extraListsBatterySignalAndSkipsWhatTheStatusShows() {
        val d = DeviceFixtures.sensor(type = "Temp + Humidity", subType = "THGN122", data = "21.5 C, 45 %") {
            put("BatteryLevel", 80)
            put("SignalLevel", 5)
            put("Barometer", 1013)
            put("HumidityStatus", "Comfortable")
        }
        val c = WidgetContent.of(d, labels)
        assertEquals("21.5 C, 45 %", c.status)
        assertEquals("Battery 80% • Signal 5 • 1013 hPa", c.extra)
    }

    @Test
    fun extraIsNullWithoutAdditionalData() {
        val c = WidgetContent.of(DeviceFixtures.device(), labels)
        assertNull(c.extra)
        assertNull(c.lastUpdate)
    }

    @Test
    fun extraDoesNotRepeatTheUsageAndLastUpdateIsLabelled() {
        val d = DeviceFixtures.sensor(type = "Usage", subType = "Electric", data = "x") {
            put("Usage", "230 Watt")
            put("LastUpdate", "2024-03-05 12:30:00")
        }
        val c = WidgetContent.of(d, labels)
        assertEquals("230 W", c.status)
        assertNull(c.extra)
        assertEquals("Updated: 2024-03-05 12:30:00", c.lastUpdate)
    }

    @Test
    fun isOnFollowsTheDeviceState() {
        assertEquals(true, WidgetContent.of(DeviceFixtures.device(status = "On"), labels).isOn)
        assertEquals(false, WidgetContent.of(DeviceFixtures.device(status = "Off"), labels).isOn)
    }

    @Test
    fun extrasAreTheItemsOfExtraInOrder() {
        val d = DeviceFixtures.sensor(type = "Temp + Humidity", subType = "THGN122", data = "21.5 C, 45 %") {
            put("BatteryLevel", 80)
            put("SignalLevel", 5)
            put("Barometer", 1013)
        }
        val c = WidgetContent.of(d, labels)
        assertEquals(listOf("Battery 80%", "Signal 5", "1013 hPa"), c.extras)
        assertEquals(c.extra, c.extras.joinToString(" • "))
        assertEquals(emptyList<String>(), WidgetContent.of(DeviceFixtures.device(), labels).extras)
    }

    private fun level(d: nl.hnogames.domoticzapi.Containers.DevicesInfo) = WidgetContent.of(d, labels).levelPercent

    @Test
    fun levelPercentForDimmersAndPercentBlinds() {
        assertEquals(40, level(DeviceFixtures.device(switchTypeVal = 7, status = "Set Level: 40 %") { put("LevelInt", 40); put("MaxDimLevel", 100) }))
        // 16 of 32
        assertEquals(50, level(DeviceFixtures.device(switchTypeVal = 7, status = "Set Level: 50 %") { put("LevelInt", 16); put("MaxDimLevel", 32) }))
        // MaxDimLevel 0 means a 0..100 scale
        assertEquals(50, level(DeviceFixtures.device(switchTypeVal = 7, status = "Set Level: 50 %") { put("LevelInt", 50); put("MaxDimLevel", 0) }))
        assertEquals(70, level(DeviceFixtures.device(switchTypeVal = 13, status = "Open") { put("LevelInt", 70) }))
        assertEquals(30, level(DeviceFixtures.device(switchTypeVal = 21, status = "Open") { put("LevelInt", 30) }))
    }

    @Test
    fun aDimmerThatIsOffIsAtZero() {
        assertEquals(0, level(DeviceFixtures.device(switchTypeVal = 7, status = "Off") { put("LevelInt", 40); put("MaxDimLevel", 100) }))
    }

    @Test
    fun noLevelForSwitchesScenesAndSensors() {
        assertNull(level(DeviceFixtures.device()))
        assertNull(level(DeviceFixtures.device(type = "Scene", subType = null, switchTypeVal = 0, status = "Off")))
        assertNull(level(DeviceFixtures.sensor()))
    }

    private val zone = ZoneId.of("Europe/Amsterdam")
    // 2026-12-17 10:00 local
    private val now = Instant.parse("2026-12-17T09:00:00Z")

    private fun short(raw: String, l: WidgetLabels = labels) = WidgetContent.shortTime(raw, now, zone, l)

    @Test
    fun shortTimeIsTheTimeToday() {
        assertEquals("08:05", short("2026-12-17 08:05:33"))
        assertEquals("8:05 AM", short("2026-12-17 08:05:33", WidgetLabels({ "" }, { "" }, { it }, "", is24Hour = false, locale = Locale.US)))
    }

    @Test
    fun shortTimeSaysYesterdayAndTheTime() {
        assertEquals("Yesterday 23:59", short("2026-12-16 23:59:00"))
    }

    @Test
    fun shortTimeIsTheDateWhenOlder() {
        assertEquals("12 Dec", short("2026-12-12 09:00:00"))
        assertEquals("31 Dec", short("2025-12-31 09:00:00"))
    }

    @Test
    fun shortTimeKeepsATextItCannotParse() {
        assertEquals("a while ago", short("a while ago"))
        assertEquals("2026-12-17", short("2026-12-17"))
    }

    @Test
    fun contentCarriesTheShortTimeOnlyWhenThereIsALastUpdate() {
        val d = DeviceFixtures.device { put("LastUpdate", "2026-12-17 08:05:33") }
        assertEquals("08:05", WidgetContent.of(d, labels, now, zone).lastUpdateShort)
        assertNull(WidgetContent.of(DeviceFixtures.device(), labels, now, zone).lastUpdateShort)
    }
}
