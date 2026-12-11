package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticz.ui.device.SensorLogRoute.Companion.Subject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SensorLogRouteTest {
    private fun subject(
        family: DeviceFamily = DeviceFamily.SENSOR, name: String = "Living", type: String? = null,
        subType: String? = null, typeImg: String? = null
    ) = Subject(family, name, type, subType, typeImg)

    @Test
    fun aTextDeviceOpensItsTextLogOnEveryPage() {
        for (kind in LogKind.entries)
            assertEquals(SensorLogRoute.TextLog, SensorLogRoute.route(subject(DeviceFamily.TEXT, subType = "Text"), kind))
    }

    @Test
    fun aTextOrAlertSubTypeOpensTheTextLogEvenIfTheFamilyIsNotText() {
        for (kind in LogKind.entries) {
            assertEquals(SensorLogRoute.TextLog, SensorLogRoute.route(subject(subType = "text"), kind))
            assertEquals(SensorLogRoute.TextLog, SensorLogRoute.route(subject(subType = "Alert"), kind))
        }
    }

    @Test
    fun aTemperatureSensorOpensTheTempGraphWithThreeSteps() {
        val route = SensorLogRoute.route(subject(name = "Living room", type = "Temp", subType = "LaCrosse"), LogKind.TEMPERATURE)
        assertEquals(SensorLogRoute.Graph("temp", 3, "Living room"), route)
    }

    @Test
    fun aUtilityUsesTheUtilityGraphAndItsSubTypeAsTitle() {
        assertEquals(
            SensorLogRoute.Graph("counter", 2, "Electric"),
            SensorLogRoute.route(subject(subType = "Electric"), LogKind.UTILITY)
        )
        assertEquals(
            SensorLogRoute.Graph("counter", 1, "Gas"),
            SensorLogRoute.route(subject(subType = "Gas"), LogKind.UTILITY)
        )
        assertEquals(
            SensorLogRoute.Graph("temp", 2, "SetPoint"),
            SensorLogRoute.route(subject(family = DeviceFamily.THERMOSTAT, subType = "SetPoint"), LogKind.UTILITY)
        )
        assertEquals(
            SensorLogRoute.Graph("Percentage", 2, "Custom Sensor"),
            SensorLogRoute.route(subject(subType = "Custom Sensor"), LogKind.UTILITY)
        )
    }

    @Test
    fun aWeatherSensorUsesTheWeatherGraphWithFourStepsAndTheTranslatedType() {
        val wind = subject(type = "Wind", subType = "WTGR800", typeImg = "Wind")
        assertEquals(SensorLogRoute.Graph("wind", 4, "Wind"), SensorLogRoute.route(wind, LogKind.WEATHER))
        assertEquals(
            SensorLogRoute.Graph("wind", 4, "Wind speed"),
            SensorLogRoute.route(wind, LogKind.WEATHER) { type, _ -> if (type == "Wind") "Wind speed" else type }
        )
        val temp = subject(type = "Temp", subType = "LaCrosse", typeImg = "temperature")
        assertEquals("temp", (SensorLogRoute.route(temp, LogKind.WEATHER) as SensorLogRoute.Graph).type)
        val visibility = subject(type = "General", subType = "Visibility", typeImg = "visibility")
        assertEquals("counter", (SensorLogRoute.route(visibility, LogKind.WEATHER) as SensorLogRoute.Graph).type)
        val baro = subject(type = "General", subType = "Barometer", typeImg = "baro")
        assertEquals("temp", (SensorLogRoute.route(baro, LogKind.WEATHER) as SensorLogRoute.Graph).type)
    }

    @Test
    fun aMissingTranslationFallsBackToTheGraphType() {
        val route = SensorLogRoute.route(subject(type = "Rain", typeImg = "Rain"), LogKind.WEATHER) { _, fallback -> fallback }
        assertEquals(SensorLogRoute.Graph("rain", 4, "rain"), route)
    }

    @Test
    fun kindOfPicksThePageOfASensorAndNothingForSwitches() {
        assertEquals(LogKind.WEATHER, SensorLogRoute.kindOf(DeviceFamily.SENSOR, "Wind", "WTGR800", "Wind"))
        assertEquals(LogKind.WEATHER, SensorLogRoute.kindOf(DeviceFamily.SENSOR, "Rain", "TFA", "Rain"))
        assertEquals(LogKind.WEATHER, SensorLogRoute.kindOf(DeviceFamily.SENSOR, "UV", "UVN800", "uv"))
        assertEquals(LogKind.WEATHER, SensorLogRoute.kindOf(DeviceFamily.SENSOR, "General", "Barometer", "baro"))
        assertEquals(LogKind.TEMPERATURE, SensorLogRoute.kindOf(DeviceFamily.SENSOR, "Temp + Humidity", "THGN122", "temperature"))
        assertEquals(LogKind.TEMPERATURE, SensorLogRoute.kindOf(DeviceFamily.SENSOR, "Humidity", "LaCrosse", "temperature"))
        assertEquals(LogKind.TEMPERATURE, SensorLogRoute.kindOf(DeviceFamily.THERMOSTAT, "Heating", "Zone", "heating"))
        assertEquals(LogKind.UTILITY, SensorLogRoute.kindOf(DeviceFamily.SENSOR, "P1 Smart Meter", "Energy", "counter"))
        assertEquals(LogKind.UTILITY, SensorLogRoute.kindOf(DeviceFamily.THERMOSTAT, "Thermostat", "SetPoint", "override_mini"))
        assertEquals(LogKind.UTILITY, SensorLogRoute.kindOf(DeviceFamily.TEXT, "General", "Text", "text"))
        assertNull(SensorLogRoute.kindOf(DeviceFamily.TOGGLE, "Light/Switch", "Switch", "Light"))
        assertNull(SensorLogRoute.kindOf(DeviceFamily.SCENE, "Scene", null, null))
        assertNull(SensorLogRoute.kindOf(DeviceFamily.BINARY_SENSOR, "Light/Switch", "Switch", "motion"))
    }
}
