package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.Badge
import nl.hnogames.domoticz.ui.device.CellState
import nl.hnogames.domoticz.ui.device.DeviceCategory
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFixtures.scene
import nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.device.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TileContentTest {
    private val m = mapper(MapperConfig(tempSign = "C"))

    private fun content(model: DeviceUiModel) = TileContent.of(model)
    private fun raw(s: String) = UiText.Raw(s)
    private fun dimmer(status: String, level: Int = 40) =
        m.fromDevice(device(switchTypeVal = 7, status = status) { put("LevelInt", level); put("MaxDimLevel", 100) })

    @Test fun toggleShowsItsStatusAsIs() {
        val c = content(m.fromDevice(device(status = "On")))
        assertNull(c.value)
        assertEquals(raw("On"), c.status)
        assertEquals(1, c.statusMaxLines)
        assertEquals(TileRole.ON_HUE, c.role)
        assertEquals(TileRole.OFF, content(m.fromDevice(device(status = "Off"))).role)
    }

    @Test fun dimmerShowsPercentWhenOnAndOffOtherwise() {
        val on = content(dimmer("On", 40))
        assertEquals(raw("40%"), on.status)
        assertEquals(TileRole.ON_LEVEL, on.role)
        assertNull(on.value)
        val off = content(dimmer("Off", 40))
        assertEquals(UiText.Res(R.string.button_state_off), off.status)
        assertEquals(TileRole.OFF, off.role)
    }

    @Test fun colourLightShowsPercentToo() {
        val model = m.fromDevice(device(subType = "RGB", switchTypeVal = 7) { put("LevelInt", 70); put("MaxDimLevel", 100) })
        assertEquals(DeviceFamily.COLOR_LIGHT, model.family)
        assertEquals(raw("70%"), content(model).status)
    }

    private fun blind(status: String, level: Int = 30) =
        m.fromDevice(device(switchTypeVal = 13, status = status) { put("LevelInt", level); put("MaxDimLevel", 100) })

    @Test fun percentBlindShowsOpenClosedOrPercent() {
        assertEquals(UiText.Res(R.string.button_state_closed), content(blind("Closed")).status)
        assertEquals(UiText.Res(R.string.button_state_open), content(blind("Open")).status)
        assertEquals(raw("30%"), content(blind("Set Level: 30 %")).status)
        assertEquals(TileRole.ON_LEVEL, content(blind("Open")).role)
    }

    @Test fun selectorShowsTheOptionLabel() {
        val model = m.fromDevice(device(switchTypeVal = 18) { put("LevelNames", "Off|Low|High"); put("LevelInt", 10); put("LevelOffHidden", false) })
        assertEquals(raw("Low"), content(model).status)
    }

    @Test fun groupShowsOnOffOrMixed() {
        fun group(status: String) = m.fromScene(scene(type = "Group", status = status))
        assertEquals(UiText.Res(R.string.button_state_on), content(group("On")).status)
        assertEquals(UiText.Res(R.string.button_state_off), content(group("Off")).status)
        assertEquals(UiText.Res(R.string.group_mixed), content(group("Mixed")).status)
        assertEquals(TileRole.OFF, content(group("Mixed")).role)
    }

    @Test fun sceneShowsSceneAndIsStateless() {
        val c = content(m.fromScene(scene()))
        assertEquals(UiText.Res(R.string.tile_status_scene), c.status)
        assertEquals(TileRole.STATELESS, c.role)
    }

    @Test fun sensorValueIsTheFirstPartOfTheStatus() {
        val c = content(m.fromDevice(sensor(data = "21.5 C, 45 %, Comfortable") { put("Temp", 21.5) }))
        assertEquals(raw("21.5 C"), c.value)
        assertEquals(raw("45 % · Comfortable"), c.status)
        assertEquals(TileRole.STATELESS, c.role)
        assertEquals(1, c.statusMaxLines)
    }

    @Test fun sensorWithOnePartHasAnEmptyStatus() {
        val c = content(m.fromDevice(sensor(data = "21.5 C") { put("Temp", 21.5) }))
        assertEquals(raw("21.5 C"), c.value)
        assertEquals(raw(""), c.status)
    }

    @Test fun sensorValueIsTheUsageWhenPresent() {
        val c = content(m.fromDevice(sensor(type = "Usage", subType = "Electric", data = "1234 kWh, 5 A", typeImg = "current") { put("Usage", "500 Watt") }))
        assertEquals(raw("500W"), c.value)
        assertEquals(raw("1234 kWh · 5 A"), c.status)
    }

    @Test fun plainThermostatShowsTheSetpoint() {
        val model = m.fromDevice(sensor(type = "Thermostat", subType = "SetPoint", data = "21.5", typeImg = "override_mini") {
            put("SetPoint", "21.5"); put("vunit", "°C")
        })
        assertEquals(DeviceFamily.THERMOSTAT, model.family)
        val c = content(model)
        assertEquals(raw("21.5 °C"), c.value)
        assertEquals(TileRole.STATELESS, c.role)
    }

    @Test fun wholeSetpointHasNoDecimals() {
        val model = m.fromDevice(sensor(type = "Thermostat", subType = "SetPoint", data = "21", typeImg = "override_mini") { put("SetPoint", "21.0") })
        assertEquals(raw("21"), content(model).value)
    }

    @Test fun evohomeZoneShowsTheTemperatureAndTheSetpointAsStatus() {
        val model = m.fromDevice(sensor(type = "Heating", subType = "Zone", data = "20.5 C, 21.0", typeImg = "override_mini") {
            put("Temp", 20.5); put("SetPoint", "21.0"); put("HardwareName", "evohome"); put("Status", "TemporaryOverride")
        })
        assertEquals(true, model.isEvohomeZone)
        val c = content(model)
        assertEquals(raw("20.5 C"), c.value)
        assertEquals(UiText.Join(listOf(UiText.Res(R.string.set_point), raw("21.0 C")), " "), c.status)
    }

    @Test fun textShowsItsTextAndWideTextGetsTwoLines() {
        fun text(s: String) = m.fromDevice(sensor(type = "General", subType = "Text", data = s, typeImg = "text"))
        val short = content(text("Hello"))
        assertNull(short.value)
        assertEquals(raw("Hello"), short.status)
        assertEquals(1, short.statusMaxLines)
        assertEquals(2, content(text("a".repeat(25))).statusMaxLines)
        assertEquals(2, content(text("a\nb")).statusMaxLines)
        assertEquals(TileRole.STATELESS, short.role)
    }

    @Test fun alertTextIsWideWithTwoLinesAndLightsUpWhenOn() {
        val model = m.fromDevice(sensor(type = "General", subType = "Alert", data = "Level 3", typeImg = "Alert"))
        val c = content(model)
        assertEquals(2, c.statusMaxLines)
        assertEquals(raw("Level 3"), c.status)
        assertEquals(TileRole.ON_HUE, content(model.copy(cellState = CellState.ON)).role)
        assertEquals(TileRole.OFF, content(model.copy(cellState = CellState.OFF)).role)
    }

    @Test fun binarySensorAlertIsOnOff() {
        val model = m.fromDevice(device(switchTypeVal = 2, status = "Open"))
        assertEquals(DeviceCategory.ALERT, model.category)
        assertEquals(TileRole.ON_HUE, content(model).role)
    }

    @Test fun unreachableIsOfflineWithItsOwnStatusAndNoValue() {
        val base = m.fromDevice(sensor(data = "21.5 C") { put("Temp", 21.5) })
        val c = content(base.copy(badges = base.badges + Badge.UNREACHABLE))
        assertEquals(TileRole.OFFLINE, c.role)
        assertEquals(UiText.Res(R.string.tile_status_unreachable), c.status)
        assertNull(c.value)
        val toggle = m.fromDevice(device())
        assertEquals(TileRole.OFFLINE, content(toggle.copy(badges = setOf(Badge.UNREACHABLE))).role)
    }

    @Test fun unknownShowsItsStatus() {
        val model = m.fromDevice(device(switchTypeVal = 6, status = "Open"))
        assertEquals(DeviceFamily.UNKNOWN, model.family)
        assertEquals(raw("Open"), content(model).status)
    }

    private fun labeled(label: Int, value: String) = UiText.Join(listOf(UiText.Res(label), raw(value)), " ")

    @Test fun wideSensorGetsTwoStatusLines() {
        val wide = m.fromDevice(sensor(type = "Rain", subType = "Rain", data = "0.0 mm", typeImg = "rain") { put("Rain", "12.5"); put("RainRate", "0.5") })
        assertEquals(2, content(wide).statusMaxLines)
        assertEquals(1, content(m.fromDevice(sensor(data = "21.5 C") { put("Temp", 21.5) })).statusMaxLines)
    }

    @Test fun oneDataPartTakesTheOtherValuesFromSecondary() {
        val c = content(m.fromDevice(sensor(type = "Rain", subType = "Rain", data = "0.0 mm", typeImg = "rain") { put("Rain", "12.5"); put("RainRate", "0.5") }))
        assertEquals(raw("0.0 mm"), c.value)
        assertEquals(UiText.Join(listOf(labeled(R.string.rain, "12.5"), labeled(R.string.rainrate, "0.5")), " · "), c.status)
    }

    @Test fun narrowSensorKeepsItsStatusLineClean() {
        val model = m.fromDevice(sensor(type = "Rain", subType = "Rain", data = "0.0 mm", typeImg = "rain") { put("Rain", "12.5") })
        assertEquals(1, TileSpan.of(model))
        val c = content(model)
        assertEquals(raw("0.0 mm"), c.value)
        assertEquals(raw(""), c.status)
    }

    @Test fun secondaryValuesAlreadyInDataAreSkipped() {
        val c = content(m.fromDevice(sensor(type = "General", subType = "Counter", data = "5 kWh", typeImg = "counter") { put("CounterToday", "5 kWh"); put("Counter", "900 kWh") }))
        assertEquals(raw("5 kWh"), c.value)
        assertEquals(labeled(R.string.total, "900 kWh"), c.status)
    }

    @Test fun usageKeepsItsHeadlineAndAddsTheRest() {
        val c = content(m.fromDevice(sensor(type = "Usage", subType = "Electric", data = "1234 kWh", typeImg = "current") { put("Usage", "500 Watt"); put("CounterToday", "3 kWh") }))
        assertEquals(raw("500W"), c.value)
        assertEquals(UiText.Join(listOf(raw("1234 kWh"), labeled(R.string.today, "3 kWh")), " · "), c.status)
    }

    @Test fun rawSemicolonStatusIsSplitAndBareNumbersDropped() {
        val base = m.fromDevice(sensor(type = "Rain", subType = "Rain", data = "0.0 mm", typeImg = "rain") { put("Rain", "12.5"); put("RainRate", "0.5") })
        val c = content(base.copy(status = raw("1;2 kWh;x;7")))
        assertEquals(raw("1"), c.value)
        assertEquals(raw("2 kWh · x"), c.status)
    }

    @Test fun narrowSemicolonTileHasNoStatus() {
        val base = m.fromDevice(sensor(type = "Rain", subType = "Rain", data = "0.0 mm", typeImg = "rain") { put("Rain", "12.5") })
        assertEquals(1, TileSpan.of(base))
        val c = content(base.copy(status = raw("1;2 kWh;x")))
        assertEquals(raw("1"), c.value)
        assertEquals(raw(""), c.status)
    }

    @Test fun wideWindTileShowsHeadlineAndSecondarySummary() {
        val model = m.fromDevice(sensor(type = "Wind", subType = "WTGR800", data = "202.5;SSW;10;12;8.0;8.0", typeImg = "wind") {
            put("Speed", "10"); put("DirectionStr", "SSW"); put("Direction", "202.5"); put("Gust", "12")
        })
        assertEquals(2, TileSpan.of(model))
        val c = content(model)
        assertEquals(raw("10 SSW"), c.value)
        assertEquals(UiText.Join(listOf(UiText.Res(R.string.wind_gust), raw("12")), " "), c.status)
    }

    @Test fun windGustEqualToSpeedStaysWhileSpeedAndDirectionAreHidden() {
        val model = m.fromDevice(sensor(type = "Wind", subType = "WTGR800", data = "202.5;SSW;10;10;8.0;8.0", typeImg = "wind") {
            put("Speed", "10"); put("DirectionStr", "SSW"); put("Direction", "202.5"); put("Gust", "10")
        })
        val c = content(model)
        assertEquals(raw("10 SSW"), c.value)
        assertEquals(UiText.Join(listOf(UiText.Res(R.string.wind_gust), raw("10")), " "), c.status)
    }

    @Test fun windWithoutACompassWordKeepsTheDirectionLine() {
        val model = m.fromDevice(sensor(type = "Wind", subType = "WTGR800", data = "202.5;;10;12;8.0;8.0", typeImg = "wind") {
            put("Speed", "10"); put("DirectionStr", ""); put("Direction", "202.5"); put("Gust", "12")
        })
        val c = content(model)
        val status = c.status.toString()
        assertTrue(status, status.contains("202.5"))
    }

    @Test fun rawSemicolonStatusWithUsageKeepsTokenZero() {
        val base = m.fromDevice(sensor(type = "Usage", subType = "Electric", data = "1234 kWh", typeImg = "current") { put("Usage", "500 Watt"); put("CounterToday", "3 kWh") })
        val c = content(base.copy(status = raw("abc;def kWh")))
        assertEquals(raw("500W"), c.value)
        assertEquals(raw("abc · def kWh"), c.status)
    }

    @Test fun wideP1TileDoesNotRepeatTheUsageInTheStatus() {
        val model = m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "123;456;0;0;300;20", typeImg = "counter") {
            put("Usage", "300 Watt"); put("UsageDeliv", "20 Watt"); put("CounterToday", "1.5 kWh")
        })
        assertEquals(2, TileSpan.of(model))
        val c = content(model)
        assertEquals(raw("280W"), c.value)
        assertEquals(UiText.Join(listOf(UiText.Res(R.string.today), raw("1.5 kWh")), " "), c.status)
    }

    @Test fun textTileKeepsItsSemicolons() {
        val c = content(m.fromDevice(sensor(type = "General", subType = "Text", data = "a;b", typeImg = "text")))
        assertEquals(raw("a;b"), c.status)
    }

    private val tempRanges = """[{"from":0,"to":20,"color":"#2196f3"},{"from":20,"to":40,"color":"#f44336"}]"""
    private fun rangeSensor(extra: org.json.JSONObject.() -> Unit = {}) =
        m.fromDevice(sensor(data = "21.5 C") { put("Temp", 21.5); put("Color", """{"temp":$tempRanges}"""); extra() })

    @Test fun sensorWithRangesCarriesTheBar() {
        val bar = content(rangeSensor()).rangeBar
        assertEquals(2, bar!!.ranges.size)
        assertEquals(21.5, bar.value!!, 1e-9)
    }

    @Test fun offlineSensorHasNoBar() {
        val model = rangeSensor()
        assertTrue(model.rangeBar != null)
        assertNull(content(model.copy(badges = model.badges + Badge.UNREACHABLE)).rangeBar)
    }

    @Test fun settingOffLeavesNoBar() {
        val model = rangeSensor()
        assertTrue(TileContent.of(model, showRangeBar = true).rangeBar != null)
        assertNull(TileContent.of(model, showRangeBar = false).rangeBar)
        // the model keeps its bar: the detail sheet still shows the range section
        assertTrue(model.rangeBar != null)
    }

    @Test fun sensorWithCameraHasNoBar() {
        val model = rangeSensor()
        assertTrue(content(model.copy(cameraIdx = null)).rangeBar != null)
        assertNull(content(model.copy(cameraIdx = 3)).rangeBar)
    }

    @Test fun dimmerHasNoBar() {
        val model = dimmer("Set Level: 40 %")
        assertNull(content(model).rangeBar)
        assertNull(content(model.copy(rangeBar = rangeSensor().rangeBar)).rangeBar)
    }

    @Test fun sensorWithoutRangesHasNoBar() {
        assertNull(content(m.fromDevice(sensor(data = "21.5 C") { put("Temp", 21.5) })).rangeBar)
    }
}
