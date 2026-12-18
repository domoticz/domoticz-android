package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticz.ui.device.color.ColorLightMode
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFixtures.scene
import nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor
import nl.hnogames.domoticzapi.R as ApiR
import nl.hnogames.domoticz.ui.device.card.TileSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class DeviceUiMapperSensorTest {
    private val m = mapper()
    private val celsius = mapper(MapperConfig(tempSign = "C", windSign = "m/s"))
    private val fahrenheit = mapper(MapperConfig(tempSign = "F"))

    private fun labeled(label: Int, value: String) = UiText.Labeled(UiText.Res(label), UiText.Raw(value))

    // region thermostat

    private fun thermostat(subType: String = "SetPoint", type: String = "Thermostat", extra: org.json.JSONObject.() -> Unit = {}) =
        m.fromDevice(sensor(type = type, subType = subType, data = "21.5", typeImg = "override_mini") {
            put("SetPoint", "21.5")
            extra()
        })

    @Test
    fun thermostatFamilies() {
        for ((type, sub) in listOf("Thermostat" to "SetPoint", "thermostat" to "SetPoint", "Heating" to "SetPoint", "Heating" to "Smartwares", "Thermostat" to "Other")) {
            val model = thermostat(sub, type)
            assertEquals("$type/$sub", DeviceFamily.THERMOSTAT, model.family)
            assertEquals(DeviceCategory.HEAT, model.category)
            assertEquals(TapAction.OPEN_SHEET, model.tap)
            assertEquals(1, TileSpan.of(model))
            assertEquals(CellState.ON, model.cellState)
            assertEquals("$type/$sub", SparkKey(1, "temp"), model.spark)
        }
    }

    @Test
    fun setpointFields() {
        val model = thermostat {
            put("step", 0.1); put("min", 5); put("max", 30); put("vunit", "C")
        }
        assertEquals(listOf<DeviceControl>(DeviceControl.Setpoint(21.5, 0.1, 5.0, 30.0, "C")), model.controls)
        assertEquals(labeled(R.string.set_point, "21.5"), model.status)
    }

    @Test
    fun setpointDefaultsWhenTheDeviceReportsNone() {
        val s = thermostat().controls.single() as DeviceControl.Setpoint
        assertEquals(0.5, s.step, 0.0)
        assertNull(s.min)
        assertNull(s.max)
        assertNull(s.unit)
    }

    @Test
    fun thermostatWithModesAlsoGetsAModeSelector() {
        val model = thermostat { put("Modes", "0;Off;1;Heat;"); put("Mode", 1) }
        assertEquals(2, model.controls.size)
        assertEquals(DeviceControl.ModeSelector(listOf("Off", "Heat"), 1), model.controls[1])
        assertEquals(labeled(R.string.set_mode, "Heat"), model.status)
    }

    @Test
    fun thermostatModeDevice() {
        val model = m.fromDevice(sensor(type = "General", subType = "Thermostat Mode", data = "Heat", typeImg = "mode") {
            put("Modes", "0;Off;1;Heat;2;Cool;"); put("Mode", 2)
        })
        assertEquals(DeviceFamily.THERMOSTAT_MODE, model.family)
        assertEquals(TapAction.OPEN_SHEET, model.tap)
        assertEquals(1, TileSpan.of(model))
        assertEquals(listOf<DeviceControl>(DeviceControl.ModeSelector(listOf("Off", "Heat", "Cool"), 2)), model.controls)
        assertEquals(labeled(R.string.set_mode, "Cool"), model.status)
        // a mode id outside the list selects nothing
        val outOfRange = m.fromDevice(sensor(type = "General", subType = "Thermostat Mode", data = "Heat") {
            put("Modes", "0;Off;1;Heat;"); put("Mode", 7)
        })
        assertNull((outOfRange.controls.single() as DeviceControl.ModeSelector).selectedIndex)
        assertEquals(UiText.Raw("Heat"), outOfRange.status)
    }

    // endregion

    // region heating and evohome

    private fun heating(hardware: String, temp: Double = 20.5, mapper: DeviceUiMapper = celsius, status: String = "TemporaryOverride", extra: org.json.JSONObject.() -> Unit = {}) =
        mapper.fromDevice(sensor(type = "Heating", subType = "Zone", data = "$temp C, 21.0", typeImg = "override_mini") {
            put("Temp", temp); put("SetPoint", "21.0"); put("HardwareName", hardware); put("Status", status)
            extra()
        })

    @Test
    fun evohomeZoneIsAThermostat() {
        val model = heating("evohome")
        assertEquals(DeviceFamily.THERMOSTAT, model.family)
        assertEquals(DeviceCategory.HEAT, model.category)
        assertEquals(1, TileSpan.of(model))
        assertEquals(TapAction.OPEN_SHEET, model.tap)
        assertEquals(listOf<DeviceControl>(DeviceControl.Setpoint(21.0, 0.5, null, null, null)), model.controls)
        assertEquals("TemporaryOverride", model.evohomeZoneState)
        assertEquals(labeled(R.string.temperature, "20.5 C"), model.status)
        assertEquals(listOf<UiText>(labeled(R.string.set_point, "21.0 C")), model.secondary)
        assertEquals("evohome", model.meta.hardwareName)
        assertEquals(SparkKey(1, "temp"), model.spark)
    }

    @Test
    fun freezingEvohomeZoneIsCoolWithTheFreezingIcon() {
        val frozen = heating("evohome", temp = -1.0)
        assertEquals(DeviceFamily.THERMOSTAT, frozen.family)
        assertEquals(DeviceCategory.COOL, frozen.category)
        assertEquals(ApiR.drawable.dz_ac_unit_fill, frozen.icon.onRes)
        assertEquals(DeviceCategory.HEAT, heating("evohome", temp = 5.0).category)
        assertEquals(DeviceCategory.COOL, heating("evohome", temp = 25.0, mapper = fahrenheit).category)
    }

    @Test
    fun protectedDeviceWithoutASetpointHasNoSetpointControl() {
        val sensor = heating("RFXCom") { put("Protected", true) }
        assertTrue(sensor.isProtected)
        assertTrue(sensor.controls.none { it is DeviceControl.Setpoint })
    }

    @Test
    fun otherHeatingIsAReadOnlySensor() {
        val model = heating("RFXCom")
        assertEquals(DeviceFamily.SENSOR, model.family)
        assertEquals(DeviceCategory.HEAT, model.category)
        assertTrue(model.controls.isEmpty())
        assertNull(model.evohomeZoneState)
        assertEquals(TapAction.OPEN_SHEET, model.tap)
        assertEquals(1, TileSpan.of(model))
        assertEquals(SparkKey(1, "temp"), model.spark)
    }

    @Test
    fun heatingWithoutTemperatureShowsData() {
        val model = celsius.fromDevice(sensor(type = "Heating", subType = "Zone", data = "n/a", typeImg = "override_mini"))
        assertEquals(labeled(R.string.temperature, "n/a"), model.status)
        assertTrue(model.secondary.isEmpty())
    }

    @Test
    fun freezingHeatingIsCoolWithTheFreezingIcon() {
        val freezing = heating("RFXCom", temp = -2.0)
        assertEquals(DeviceCategory.COOL, freezing.category)
        assertEquals(ApiR.drawable.dz_ac_unit_fill, freezing.icon.onRes)
        assertEquals(ApiR.drawable.dz_ac_unit, freezing.icon.offRes)
        assertEquals(DeviceCategory.HEAT, heating("RFXCom", temp = 0.0).category)
        assertEquals(DeviceCategory.COOL, heating("RFXCom", temp = 25.0, mapper = fahrenheit).category)
        assertEquals(DeviceCategory.HEAT, heating("RFXCom", temp = 40.0, mapper = fahrenheit).category)
    }

    @Test
    fun evohomeController() {
        val model = m.fromDevice(device(type = "Heating", subType = "Evohome", switchTypeVal = 0, switchType = "evohome", status = "AutoWithEco", data = "AutoWithEco", typeImg = "override_mini"))
        assertEquals(DeviceFamily.EVOHOME_CONTROLLER, model.family)
        assertEquals(DeviceCategory.HEAT, model.category)
        assertEquals(TapAction.OPEN_SHEET, model.tap)
        assertEquals(listOf<DeviceControl>(DeviceControl.EvohomeMode("AutoWithEco")), model.controls)
        assertEquals(UiText.ArrayMapped(R.array.evohome_states, R.array.evohome_state_names, "AutoWithEco"), model.status)
        val other = m.fromDevice(device(type = "Heating", subType = "Zone", switchTypeVal = 0, switchType = "evohome"))
        assertEquals(DeviceFamily.SENSOR, other.family)
    }

    // endregion

    // region security

    private fun security(data: String) =
        m.fromDevice(device(type = "Security", subType = "Security Panel", switchTypeVal = 0, switchType = "Security", status = data, data = data, typeImg = "security"))

    @Test
    fun securityPanelCellFollowsArmedState() {
        for (armed in listOf("Arm Home", "Arm Away")) {
            val model = security(armed)
            assertEquals(CellState.ON, model.cellState)
            assertEquals(listOf<DeviceControl>(DeviceControl.SecurityArm(true)), model.controls)
        }
        val normal = security("Normal")
        assertEquals(CellState.OFF, normal.cellState)
        assertEquals(listOf<DeviceControl>(DeviceControl.SecurityArm(false)), normal.controls)
        assertEquals(DeviceFamily.SECURITY, normal.family)
        assertEquals(TapAction.OPEN_SHEET, normal.tap)
        assertEquals(1, TileSpan.of(normal))
        assertEquals(UiText.Raw("Normal"), normal.status)
    }

    @Test
    fun securityDeviceThatIsNotAPanelIsASensor() {
        val model = m.fromDevice(device(type = "Security", subType = "X10 security", switchTypeVal = 0, switchType = "Security", status = "Normal", typeImg = "security"))
        assertEquals(DeviceFamily.SENSOR, model.family)
        assertTrue(model.controls.isEmpty())
    }

    // endregion

    // region sensors

    @Test
    fun plainSensorShowsDataAndOpensTheSheet() {
        val model = m.fromDevice(sensor(type = "Humidity", subType = "LaCrosse TX3", data = "Humidity 45 %", typeImg = "moisture"))
        assertEquals(DeviceFamily.SENSOR, model.family)
        assertEquals(UiText.Raw("Humidity 45 %"), model.status)
        assertEquals(TapAction.OPEN_SHEET, model.tap)
        assertTrue(model.controls.isEmpty())
        assertEquals(1, TileSpan.of(model))
        assertEquals(DeviceCategory.NEUTRAL, model.category)
        assertEquals(SparkKey(1, "temp"), model.spark)
    }

    @Test
    fun wattIsShortenedInTheStatus() {
        val model = m.fromDevice(sensor(type = "Usage", subType = "Electric", data = "1234 Watt", typeImg = "current"))
        assertEquals(UiText.Raw("1234W"), model.status)
        assertEquals(SparkKey(1, "counter"), model.spark)
    }

    @Test
    fun netUsageIsUsageMinusDelivery() {
        val model = m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "10.0 kWh", typeImg = "counter") {
            put("Usage", "500 Watt"); put("UsageDeliv", "200 Watt")
        })
        assertEquals(labeled(R.string.usage, "300W"), model.secondary.first())
        val noDelivery = m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "10.0 kWh", typeImg = "counter") {
            put("Usage", "500 Watt")
        })
        assertEquals(labeled(R.string.usage, "500W"), noDelivery.secondary.first())
        val unparsable = m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "x", typeImg = "counter") {
            put("Usage", "n/a Watt"); put("UsageDeliv", "1 Watt")
        })
        assertEquals(labeled(R.string.usage, "n/aW"), unparsable.secondary.first())
    }

    @Test
    fun todayDeliveryAndTotalLines() {
        val model = m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "1234.5 kWh", typeImg = "counter") {
            put("Usage", "100 Watt"); put("CounterToday", "2.3 kWh"); put("CounterDelivToday", "0.4 kWh"); put("Counter", "5678.9 kWh")
        })
        assertEquals(
            listOf<UiText>(
                labeled(R.string.usage, "100W"), labeled(R.string.today, "2.3 kWh"),
                labeled(R.string.delivery, "0.4 kWh"), labeled(R.string.total, "5678.9 kWh")
            ),
            model.secondary
        )
    }

    @Test
    fun totalIsOmittedWhenItEqualsData() {
        val model = m.fromDevice(sensor(type = "RFXMeter", subType = "RFXMeter counter", data = "42", typeImg = "counter") { put("Counter", "42") })
        assertTrue(model.secondary.none { it is UiText.Labeled && it.label == UiText.Res(R.string.total) })
        assertTrue(model.secondary.isEmpty())
    }

    @Test
    fun negativeAndZeroDewPointAreShownAndAbsentIsNot() {
        fun dew(block: org.json.JSONObject.() -> Unit) = celsius.fromDevice(sensor(type = "Temp + Humidity", subType = "THGN122", data = "1 C", typeImg = "temperature") { put("Temp", 1.0); block() })
            .secondary.filter { it is UiText.Labeled && it.label == UiText.Res(R.string.dewPoint) }
        assertEquals(listOf<UiText>(labeled(R.string.dewPoint, "-3 C")), dew { put("DewPoint", -3) })
        assertEquals(listOf<UiText>(labeled(R.string.dewPoint, "-2.5 C")), dew { put("DewPoint", -2.5) })
        assertEquals(listOf<UiText>(labeled(R.string.dewPoint, "0 C")), dew { put("DewPoint", 0) })
        assertTrue(dew { }.isEmpty())
    }

    @Test
    fun barometerOfZeroIsNotShown() {
        val model = celsius.fromDevice(sensor(type = "Temp + Humidity + Baro", subType = "THB1", data = "1 C", typeImg = "temperature") { put("Temp", 1.0); put("Barometer", 0) })
        assertTrue(model.secondary.none { it is UiText.Labeled && it.label == UiText.Res(R.string.pressure) })
    }

    @Test
    fun deliveredTotalIsALabeledRow() {
        val model = m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "1234 kWh", typeImg = "counter") {
            put("Counter", "9000"); put("CounterDeliv", "120.500")
        })
        assertEquals(listOf<UiText>(labeled(R.string.total, "9000"), labeled(R.string.total_delivery, "120.500")), model.secondary)
        assertTrue(m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "1 kWh", typeImg = "counter") { put("CounterDeliv", "") }).secondary.isEmpty())
        assertTrue(m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "1 kWh", typeImg = "counter") { put("CounterDeliv", "0.000") }).secondary.isEmpty())
    }

    @Test
    fun weatherLines() {
        val model = celsius.fromDevice(sensor(type = "Wind", subType = "WTGR800", data = "5;NW;7;8;20;12", typeImg = "wind") {
            put("Direction", "315"); put("DirectionStr", "NW"); put("Speed", "7"); put("Chill", "3.5")
            put("DewPoint", 4); put("Temp", 12.5); put("Barometer", 1012); put("HumidityStatus", "Comfortable"); put("ForecastStr", "Sunny")
        })
        assertEquals(
            listOf<UiText>(
                UiText.Join(listOf(UiText.Res(R.string.direction), UiText.Raw("315 NW")), " "),
                UiText.Raw("Sunny"),
                labeled(R.string.speed, "7 m/s"),
                labeled(R.string.dewPoint, "4 C"),
                labeled(R.string.temp, "12.5 C"),
                labeled(R.string.pressure, "1012"),
                labeled(R.string.chill, "3.5 C"),
                labeled(R.string.humidity, "Comfortable")
            ),
            model.secondary
        )
        assertEquals(SparkKey(1, "wind"), model.spark)
        val rain = m.fromDevice(sensor(type = "Rain", subType = "Rain1", data = "0 mm", typeImg = "rain") { put("Rain", "1.5"); put("RainRate", "0.2") })
        assertEquals(listOf<UiText>(labeled(R.string.rain, "1.5"), labeled(R.string.rainrate, "0.2")), rain.secondary)
        assertEquals(SparkKey(1, "rain"), rain.spark)
    }

    @Test
    fun textSensorIsTextWithoutSparkline() {
        val model = m.fromDevice(sensor(type = "General", subType = "Text", data = "Hello", typeImg = "text"))
        assertEquals(DeviceFamily.TEXT, model.family)
        assertEquals(UiText.Raw("Hello"), model.status)
        assertNull(model.spark)
        assertNull(m.fromDevice(sensor(type = "General", subType = "Alert", data = "Level 1", typeImg = "Alert")).spark)
    }

    @Test
    fun alertSensorIsTextWithTheAlertCategory() {
        val model = m.fromDevice(sensor(type = "General", subType = "Alert", data = "Level 1", typeImg = "Alert"))
        assertEquals(DeviceFamily.TEXT, model.family)
        assertEquals(DeviceCategory.ALERT, model.category)
        assertEquals(DeviceCategory.NEUTRAL, m.fromDevice(sensor(type = "General", subType = "Text", data = "Hello", typeImg = "text")).category)
        assertEquals(DeviceCategory.NEUTRAL, m.fromDevice(sensor()).category)
    }

    @Test
    fun freezingSensorIsCoolWithTheFreezingIcon() {
        fun temp(t: Double, mapper: DeviceUiMapper) = mapper.fromDevice(sensor(data = "$t C") { put("Temp", t) })
        val frozen = temp(-3.0, celsius)
        assertEquals(DeviceCategory.COOL, frozen.category)
        assertEquals(ApiR.drawable.dz_ac_unit_fill, frozen.icon.onRes)
        assertEquals(CellState.ON, frozen.cellState)
        val mild = temp(15.0, celsius)
        assertEquals(DeviceCategory.NEUTRAL, mild.category)
        assertEquals(ApiR.drawable.dz_device_thermostat_fill, mild.icon.onRes)
        assertEquals(DeviceCategory.COOL, temp(29.0, fahrenheit).category)
        assertEquals(DeviceCategory.NEUTRAL, temp(31.0, fahrenheit).category)
        // unknown unit: never freezing
        assertEquals(DeviceCategory.NEUTRAL, temp(-30.0, m).category)
    }

    @Test
    fun p1GasMeterShowsTheGasIcon() {
        val gas = m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Gas", data = "123.456 m3", typeImg = "counter"))
        assertEquals(ApiR.drawable.dz_gas_meter_fill, gas.icon.onRes)
        val electric = m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "1 kWh", typeImg = "counter"))
        assertEquals(ApiR.drawable.dz_electric_meter_fill, electric.icon.onRes)
        assertEquals(CellState.ON, gas.cellState)
    }

    @Test
    fun nullTypeSubTypeAndDataSensorIsSafe() {
        val o = org.json.JSONObject().put("idx", "3")
        val model = m.fromDevice(nl.hnogames.domoticzapi.Containers.DevicesInfo(o))
        assertEquals(DeviceFamily.SENSOR, model.family)
        assertEquals(UiText.Raw(""), model.status)
        assertNull(model.spark)
        assertEquals(DeviceKey(KeySource.DEVICE, 3), model.key)
    }

    // endregion

    // region JSON extras, badges and meta

    private fun lamp(color: Any?) = m.fromDevice(device(subType = "RGB", switchTypeVal = 7) { if (color != null) put("Color", color) })

    @Test
    fun colourModeThreeGivesTheLampColour() {
        val rgb = lamp("""{"m":3,"t":0,"r":255,"g":128,"b":0,"cw":0,"ww":0}""")
        assertEquals(0xFFFF8000.toInt(), rgb.lampColor)
        assertEquals(DeviceControl.ColorSwatch(0xFFFF8000.toInt()), rgb.controls[1])
        assertEquals(0xFF0A141E.toInt(), lamp(org.json.JSONObject("""{"m":3,"r":10,"g":20,"b":30}""")).lampColor)
        assertEquals(0xFFFF0000.toInt(), lamp("""{"m":4,"r":255,"g":0,"b":0,"cw":0,"ww":10}""").lampColor)
    }

    @Test
    fun whiteLampsGiveTheirKelvin() {
        val warm = lamp("""{"m":2,"t":255}""")
        assertNull(warm.lampColor)
        assertEquals(DeviceControl.ColorSwatch(null, nl.hnogames.domoticz.ui.device.color.ColorLightMode.RGB, 100), warm.controls[1])
        assertEquals(nl.hnogames.domoticz.ui.device.color.ColorValue.Kelvin(0), (lamp("""{"m":2,"t":0}""").controls[1] as DeviceControl.ColorSwatch).current)
        assertEquals(50, (lamp("""{"m":1}""").controls[1] as DeviceControl.ColorSwatch).kelvin)
        assertNull((lamp("""{"m":3,"r":1,"g":2,"b":3}""").controls[1] as DeviceControl.ColorSwatch).kelvin)
        assertNull((lamp(null).controls[1] as DeviceControl.ColorSwatch).current)
    }

    @Test
    fun otherColourModesGiveNoLampColour() {
        assertNull(lamp("""{"m":2,"t":200,"r":0,"g":0,"b":0}""").lampColor)
        assertNull(lamp("""{"m":1}""").lampColor)
        assertNull(lamp("""{"m":4,"r":0,"g":0,"b":0,"cw":0,"ww":255}""").lampColor)
        assertNull(lamp("").lampColor)
        assertNull(lamp("not json").lampColor)
        assertNull(lamp(null).lampColor)
        assertEquals(DeviceControl.ColorSwatch(null), lamp(null).controls[1])
        // a plain dimmer never reports a lamp colour
        assertNull(m.fromDevice(device(subType = "Switch", switchTypeVal = 7) { put("Color", """{"m":3,"r":1,"g":2,"b":3}""") }).lampColor)
    }

    @Test
    fun unreachableBadge() {
        assertTrue(Badge.UNREACHABLE in m.fromDevice(device { put("HaveTimeout", true) }).badges)
        assertFalse(Badge.UNREACHABLE in m.fromDevice(device { put("HaveTimeout", false) }).badges)
        assertTrue(m.fromDevice(device()).badges.isEmpty())
    }

    @Test
    fun batterySentinelAndLowBattery() {
        val none = m.fromDevice(device { put("BatteryLevel", 255) })
        assertNull(none.meta.battery)
        assertFalse(Badge.LOW_BATTERY in none.badges)
        assertNull(m.fromDevice(device()).meta.battery)
        val low = m.fromDevice(device { put("BatteryLevel", 10) })
        assertEquals(10, low.meta.battery)
        assertTrue(Badge.LOW_BATTERY in low.badges)
        val ok = m.fromDevice(device { put("BatteryLevel", 11) })
        assertEquals(11, ok.meta.battery)
        assertFalse(Badge.LOW_BATTERY in ok.badges)
        assertEquals(100, m.fromDevice(device { put("BatteryLevel", 100) }).meta.battery)
    }

    @Test
    fun signalSentinels() {
        assertEquals(5, m.fromDevice(device { put("SignalLevel", 5) }).meta.signal)
        assertEquals(0, m.fromDevice(device { put("SignalLevel", 0) }).meta.signal)
        assertNull(m.fromDevice(device { put("SignalLevel", 12) }).meta.signal)
        // Domoticz reports "-" for 12 and above
        assertNull(m.fromDevice(device { put("SignalLevel", "-") }).meta.signal)
        assertNull(m.fromDevice(device()).meta.signal)
    }

    @Test
    fun protectedBadgeAndFlag() {
        val model = m.fromDevice(device { put("Protected", true) })
        assertTrue(Badge.PROTECTED in model.badges)
        assertTrue(model.isProtected)
        assertTrue(model.requiresPassword)
        assertTrue(Badge.PROTECTED in m.fromScene(scene(protected = true)).badges)
        assertFalse(Badge.PROTECTED in m.fromDevice(device()).badges)
    }

    @Test
    fun metaFields() {
        val model = m.fromDevice(device { put("LastUpdate", "2024-03-05 12:30:00"); put("HardwareName", "OpenZWave") })
        assertEquals(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse("2024-03-05 12:30:00")!!.time, model.meta.lastUpdateMillis)
        assertEquals("OpenZWave", model.meta.hardwareName)
        assertNull(m.fromDevice(device()).meta.lastUpdateMillis)
        assertNull(m.fromDevice(device { put("LastUpdate", "garbage") }).meta.lastUpdateMillis)
        assertEquals("", m.fromDevice(device()).meta.hardwareName)
    }

    @Test
    fun cameraIsGatedByConfigUsageAndIndex() {
        fun cam(show: Boolean, used: Boolean?, idx: Int?) = mapper(MapperConfig(showCameras = show)).fromDevice(device {
            if (used != null) put("UsedByCamera", used)
            if (idx != null) put("CameraIdx", idx.toString())
        }).cameraIdx
        assertEquals(4, cam(true, true, 4))
        assertEquals(0, cam(true, true, 0))
        assertNull(cam(false, true, 4))
        assertNull(cam(true, false, 4))
        assertNull(cam(true, null, null))
        assertNull(cam(true, true, -1))
    }

    @Test
    fun timersFavoriteAndNotifications() {
        assertFalse(m.fromDevice(device { put("Timers", "false") }).hasTimers)
        assertFalse(m.fromDevice(device { put("Timers", "False") }).hasTimers)
        assertTrue(m.fromDevice(device { put("Timers", "true") }).hasTimers)
        assertTrue(m.fromDevice(device()).hasTimers)
        // only switch-like families honour the field
        assertFalse(m.fromDevice(sensor { put("Timers", "true") }).hasTimers)
        assertFalse(m.fromDevice(sensor()).hasTimers)
        assertFalse(m.fromDevice(sensor(type = "General", subType = "Text", data = "x", typeImg = "text")).hasTimers)
        assertFalse(m.fromDevice(sensor(type = "Thermostat", subType = "SetPoint", typeImg = "override_mini") { put("SetPoint", "21.5") }).hasTimers)
        assertFalse(m.fromDevice(device(switchTypeVal = 8)).hasTimers)
        assertTrue(m.fromDevice(device(switchTypeVal = 7)).hasTimers)
        assertTrue(m.fromDevice(device(switchTypeVal = 18)).hasTimers)
        assertTrue(m.fromScene(scene(timers = true)).hasTimers)
        assertFalse(m.fromScene(scene(timers = false)).hasTimers)
        assertTrue(m.fromDevice(device { put("Favorite", 1) }).isFavorite)
        assertFalse(m.fromDevice(device { put("Favorite", 0) }).isFavorite)
        assertTrue(m.fromDevice(device { put("Notifications", "true") }).hasNotifications)
        assertFalse(m.fromDevice(device { put("Notifications", "false") }).hasNotifications)
        assertFalse(m.fromDevice(device()).hasNotifications)
    }

    @Test
    fun sceneInfoMeta() {
        val s = m.fromScene(scene(timers = true, favorite = 1))
        assertTrue(s.hasTimers)
        assertTrue(s.isFavorite)
        assertFalse(s.hasNotifications)
        assertFalse(m.fromScene(scene(timers = false)).hasTimers)
        assertNotNullMillis(s)
        assertNull(s.cameraIdx)
        assertNull(s.spark)
        assertEquals("Scene 5", s.name)
    }

    private fun assertNotNullMillis(model: DeviceUiModel) = assertTrue(model.meta.lastUpdateMillis != null)

    @Test
    fun hueForEveryCategory() {
        assertEquals(DeviceHue.LIGHT, DeviceCategory.LIGHT.hue)
        assertEquals(DeviceHue.HEAT, DeviceCategory.HEAT.hue)
        assertEquals(DeviceHue.COOL, DeviceCategory.COOL.hue)
        assertEquals(DeviceHue.WATER, DeviceCategory.WATER.hue)
        assertEquals(DeviceHue.ALERT, DeviceCategory.ALERT.hue)
        for (c in listOf(DeviceCategory.MEDIA, DeviceCategory.SWITCH, DeviceCategory.NEUTRAL)) assertEquals(c.name, DeviceHue.NEUTRAL, c.hue)
        assertEquals(DeviceCategory.entries.size, 8)
    }

    @Test
    fun luxSensor() {
        val model = m.fromDevice(sensor(type = "Lux", subType = "Lux", data = "123 Lux", typeImg = "lux"))
        assertEquals(DeviceFamily.SENSOR, model.family)
        assertEquals(UiText.Raw("123 Lux"), model.status)
        assertEquals(ApiR.drawable.dz_light_mode_fill, model.icon.onRes)
        assertEquals(CellState.ON, model.cellState)
        assertEquals(DeviceCategory.LIGHT, model.category)
        assertEquals(SparkKey(1, "counter"), model.spark)
        assertEquals(TapAction.OPEN_SHEET, model.tap)
    }

    @Test
    fun getdevicesFixtureMapsToTheExpectedFamilies() {
        val text = javaClass.getResourceAsStream("/devices/getdevices.json")!!.bufferedReader().readText()
        val result = org.json.JSONObject(text).getJSONArray("result")
        val families = (0 until result.length()).associate { i ->
            val row = result.getJSONObject(i)
            row.getString("Name") to celsius.fromDevice(nl.hnogames.domoticzapi.Containers.DevicesInfo(row))
        }
        assertEquals(DeviceFamily.COLOR_LIGHT, families["Livingroom lamp"]!!.family)
        assertEquals(0xFFFF0000.toInt(), families["Livingroom lamp"]!!.lampColor)
        assertEquals(DeviceFamily.SECURITY, families["Alarm panel"]!!.family)
        assertEquals(DeviceFamily.SENSOR, families["Outside temperature"]!!.family)
        assertNull(families["Outside temperature"]!!.meta.signal)
        assertEquals(DeviceFamily.SENSOR, families["Garden lux"]!!.family)
        assertEquals(DeviceCategory.LIGHT, families["Garden lux"]!!.category)
        assertEquals(CellState.ON, families["Garden lux"]!!.cellState)
        assertEquals(DeviceFamily.THERMOSTAT, families["Bathroom zone"]!!.family)
        assertTrue(Badge.UNREACHABLE in families["Garage door"]!!.badges)
        assertEquals(DeviceFamily.BLINDS_PERCENT, families["Bedroom blinds"]!!.family)
    }

    @Test
    fun rangeFixtureGivesEveryRangeDeviceABarAndNoLamp() {
        val text = javaClass.getResourceAsStream("/devices/getdevices_ranges.json")!!.bufferedReader().readText()
        val result = org.json.JSONObject(text).getJSONArray("result")
        val models = (0 until result.length()).associate { i ->
            val row = result.getJSONObject(i)
            row.getString("Name") to celsius.fromDevice(nl.hnogames.domoticzapi.Containers.DevicesInfo(row))
        }
        assertNull(models["Colour lamp"]!!.rangeBar)
        val counts = mapOf(
            "Setpoint" to 2, "Battery" to 4, "Temperature" to 3, "Outdoor weather" to 4, "Smart meter" to 3, "Gas meter" to 3,
            "Rain" to 1, "Visibility" to 2, "Water counter" to 3, "Energy" to 3, "Power" to 2, "Grid power" to 2,
            "State of charge" to 3, "Lux" to 2
        )
        for ((name, n) in counts) {
            val bar = models[name]!!.rangeBar
            assertTrue(name, bar != null)
            assertEquals(name, n, bar!!.ranges.size)
        }
        assertEquals(15.0, models["Setpoint"]!!.rangeBar!!.value!!, 0.0)
        assertEquals(432.0, models["Smart meter"]!!.rangeBar!!.value!!, 0.0)
    }

    @Test
    fun rangeFormatIsSetForSensorsAndThermostatsOnly() {
        val text = javaClass.getResourceAsStream("/devices/getdevices_ranges.json")!!.bufferedReader().readText()
        val result = org.json.JSONObject(text).getJSONArray("result")
        val models = (0 until result.length()).associate { i ->
            val row = result.getJSONObject(i)
            row.getString("Name") to celsius.fromDevice(nl.hnogames.domoticzapi.Containers.DevicesInfo(row))
        }
        assertNull(models["Colour lamp"]!!.rangeFormat)
        assertEquals(nl.hnogames.domoticz.ui.device.range.RangeFormat.Keyed("temp"), models["Temperature"]!!.rangeFormat)
        assertTrue(models["Setpoint"]!!.rangeFormat != null)
        assertTrue(models["Smart meter"]!!.rangeFormat != null)
        // a sensor without ranges is editable too, a switch is not
        val bare = m.fromDevice(sensor(data = "20 C") { put("Temp", 20.0); put("Color", "") })
        assertEquals(nl.hnogames.domoticz.ui.device.range.RangeFormat.Keyed("temp"), bare.rangeFormat)
        assertNull(bare.rangeBar)
        assertNull(m.fromDevice(device(switchTypeVal = 0, status = "On")).rangeFormat)
    }

    // endregion

    @Test
    fun theSwatchCarriesTheModeOfTheSubType() {
        fun mode(sub: String) =
            (m.fromDevice(device(subType = sub, switchTypeVal = 7) { }).controls[1] as DeviceControl.ColorSwatch).mode
        assertEquals(ColorLightMode.RGB, mode("RGB"))
        assertEquals(ColorLightMode.WW, mode("WW"))
        assertEquals(ColorLightMode.RGBWW, mode("RGBWW"))
    }
}
