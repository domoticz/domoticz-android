package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.detail.DetailFixtures as F
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.device.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailValuesTest {
    private val m = mapper(MapperConfig(tempSign = "C", windSign = "m/s"))

    private fun rows(model: DeviceUiModel) = DetailValues.rows(model)
    private fun row(label: Int, value: String) = DetailRow(UiText.Res(label), UiText.Raw(value))
    private fun idx(model: DeviceUiModel) = row(R.string.idx, model.key.idx.toString())

    @Test fun temperatureAndHumidity() {
        val model = m.fromDevice(sensor(type = "Temp + Humidity", subType = "THGN122", data = "21.5 C, 45 %", typeImg = "temperature") {
            put("Temp", 21.5); put("HumidityStatus", "Comfortable")
        })
        // the temperature is a Data part: it is not listed again as a row
        assertEquals(listOf(row(R.string.humidity, "Comfortable"), row(R.string.data, "21.5 C\n45 %"), idx(model)), rows(model))
    }

    @Test fun dewPointEqualToTheTemperatureStillShows() {
        val model = m.fromDevice(sensor(type = "Temp", subType = "LaCrosse TX3", data = "5.4 C", typeImg = "temperature") {
            put("Temp", 5.4); put("DewPoint", 5.4)
        })
        assertEquals(listOf(row(R.string.dewPoint, "5.4 C"), idx(model)), rows(model))
    }

    @Test fun todayEqualToTheDataKeepsItsRow() {
        val model = m.fromDevice(sensor(type = "General", subType = "kWh", data = "3.5 kWh", typeImg = "counter") { put("CounterToday", "3.5 kWh") })
        assertTrue(row(R.string.today, "3.5 kWh") in rows(model))
    }

    @Test fun textSensorHeaderIsNotSplitForTheDedup() {
        val model = m.fromDevice(sensor(type = "General", subType = "Text", data = "hot, 5.0 C", typeImg = "text") { put("Temp", 5.0) })
        assertTrue(rows(model).toString(), row(R.string.temp, "5.0 C") in rows(model))
    }

    @Test fun slightlyFutureLastUpdateIsJustNow() {
        assertTrue(isJustNow(-5_000L))
        assertTrue(isJustNow(0L))
        assertTrue(isJustNow(59_999L))
        assertTrue(!isJustNow(60_000L))
    }

    @Test fun secondaryRowEqualToTheHeaderIsSkipped() {
        val model = m.fromDevice(sensor(type = "Temp", subType = "LaCrosse TX3", data = "21.5 C", typeImg = "temperature") { put("Temp", 21.5) })
        assertEquals(listOf(idx(model)), rows(model))
    }

    @Test fun textSensorIsNotSplitOnCommas() {
        val text = "one, two, three " + "x".repeat(60)
        val model = m.fromDevice(sensor(type = "General", subType = "Text", data = text, typeImg = "text"))
        assertEquals(listOf(row(R.string.data, text), idx(model)), rows(model))
    }

    @Test fun electricMeterWithKwh() {
        val model = m.fromDevice(sensor(type = "P1 Smart Meter", subType = "Energy", data = "1234 kWh", typeImg = "counter") {
            put("Usage", "500 Watt"); put("CounterToday", "3.5 kWh"); put("CounterDelivToday", "1 kWh"); put("Counter", "9000")
        })
        assertEquals(
            listOf(row(R.string.usage, "500W"), row(R.string.today, "3.5 kWh"), row(R.string.delivery, "1 kWh"), row(R.string.total, "9000"), idx(model)),
            rows(model)
        )
    }

    @Test fun wind() {
        val model = m.fromDevice(sensor(type = "Wind", subType = "WTGR800", data = "5;NW;7;8;20;12", typeImg = "wind") {
            put("Direction", "315"); put("DirectionStr", "NW"); put("Speed", "7"); put("Chill", "3.5")
        })
        val r = rows(model)
        assertEquals(row(R.string.direction, "315 NW"), r[0])
        assertTrue(row(R.string.speed, "7 m/s") in r)
        assertTrue(row(R.string.chill, "3.5 C") in r)
    }

    @Test fun rain() {
        val model = m.fromDevice(sensor(type = "Rain", subType = "Rain1", data = "0 mm", typeImg = "rain") { put("Rain", "1.5"); put("RainRate", "0.2") })
        assertEquals(listOf(row(R.string.rain, "1.5"), row(R.string.rainrate, "0.2"), idx(model)), rows(model))
    }

    @Test fun evohomeZoneListsItsSetpointStateAndHardware() {
        val zoneState = UiText.ArrayMapped(R.array.evohome_zone_states, R.array.evohome_zone_state_names, "TemporaryOverride")
        assertEquals(
            listOf(row(R.string.set_point, "21.0 C"), DetailRow(UiText.Res(R.string.status), zoneState), row(R.string.hardware, "evohome"), idx(F.evohomeZone())),
            rows(F.evohomeZone()).filter { it.epochMillis == null }
        )
    }

    @Test fun hardwareAndTheIdxComeAfterTheValuesAndBeforeLastUpdate() {
        val base = m.fromDevice(sensor(type = "Rain", subType = "Rain1", data = "0 mm", typeImg = "rain") { put("Rain", "1.5") })
        val r = rows(base.copy(meta = base.meta.copy(lastUpdateMillis = 42L, hardwareName = "OpenZWave")))
        assertEquals(listOf(row(R.string.rain, "1.5"), row(R.string.hardware, "OpenZWave"), idx(base)), r.take(3))
        assertEquals(UiText.Res(R.string.last_update), r[3].label)
    }

    @Test fun blankHardwareIsNotShown() {
        val base = F.toggle()
        assertEquals(listOf(idx(base)), rows(base.copy(meta = base.meta.copy(lastUpdateMillis = null, hardwareName = "  "))))
    }

    @Test fun forecastIsBare() {
        val model = m.fromDevice(sensor(type = "Temp + Humidity + Baro", subType = "THB1", data = "21 C", typeImg = "temperature") { put("ForecastStr", "Sunny") })
        assertTrue(DetailRow(UiText.Res(R.string.detail_forecast), UiText.Raw("Sunny")) in rows(model))
    }

    @Test fun longStatusIsShownWhole() {
        val text = "a".repeat(80)
        val model = m.fromDevice(sensor(type = "General", subType = "Text", data = text, typeImg = "text"))
        assertEquals(listOf(row(R.string.data, text), idx(model)), rows(model))
    }

    @Test fun shortTextStatusIsNotRepeated() {
        val model = m.fromDevice(sensor(type = "General", subType = "Text", data = "hello", typeImg = "text"))
        assertEquals(listOf(idx(model)), rows(model))
    }

    @Test fun lastUpdateBatteryAndSignalFollowTheValues() {
        val base = m.fromDevice(sensor(type = "Rain", subType = "Rain1", data = "0 mm", typeImg = "rain") { put("Rain", "1.5") })
        val model = base.copy(meta = base.meta.copy(lastUpdateMillis = 42L, battery = 80, signal = 7))
        val r = rows(model)
        assertEquals(
            listOf(
                row(R.string.rain, "1.5"),
                idx(model),
                DetailRow(UiText.Res(R.string.last_update), UiText.Raw(""), 42L),
                row(R.string.battery_level, "80 %"),
                row(R.string.signal_level, "7")
            ),
            r
        )
    }

    @Test fun unknownBatteryAndSignalAreNotShown() {
        val base = F.toggle()
        val model = base.copy(meta = base.meta.copy(lastUpdateMillis = null, battery = null, signal = null))
        assertEquals(listOf(idx(model)), rows(model))
    }

    @Test fun sceneShowsItsIdxAndLastUpdate() {
        val scene = F.scene()
        val r = rows(scene)
        assertEquals(2, r.size)
        assertEquals(idx(scene), r[0])
        assertEquals(UiText.Res(R.string.last_update), r[1].label)
        assertTrue(r[1].epochMillis != null)
    }

    @Test fun sceneWithoutLastUpdateShowsOnlyTheIdx() {
        val scene = F.scene()
        assertEquals(listOf(idx(scene)), rows(scene.copy(meta = scene.meta.copy(lastUpdateMillis = null))))
    }
}
