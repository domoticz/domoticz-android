package nl.hnogames.domoticz.permissions

import nl.hnogames.domoticz.sensors.ChosenServer
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorState
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionReconcilerTest {
    @Test
    fun shouldRestart_truthTable() {
        for (was in listOf(null, false, true)) for (usable in listOf(false, true)) for (enabled in listOf(false, true)) {
            val expected = was == false && usable && enabled
            assertEquals("was=$was usable=$usable enabled=$enabled", expected, shouldRestart(was, usable, enabled))
        }
    }

    @Test
    fun routineKindsRestWhilePremiumHasEnded() {
        val resting = Feature.values().filter { restsWithPremium(it, true) }
        assertEquals(
            listOf(Feature.GEOFENCE, Feature.WIFI_TRIGGER, Feature.BLUETOOTH_TRIGGER, Feature.BEACON,
                Feature.QR_SCAN, Feature.SPEECH, Feature.SENSOR_LOCATION, Feature.SENSOR_BLUETOOTH,
                Feature.SENSOR_PHONE, Feature.SENSOR_NETWORK_TYPE, Feature.SENSOR_ACTIVITY,
                Feature.SENSOR_CAR_FUEL, Feature.SENSOR_CAR_MILEAGE).toSet(),
            resting.toSet(),
        )
        assertEquals(emptyList<Feature>(), Feature.values().filter { restsWithPremium(it, false) })
    }

    @Test
    fun aSensorFeatureIsInUseWhileSendingIsOnAndOneOfItsSensorsIsChosen() {
        // stands for a location sensor
        val sensor = PhoneSensor.BATTERY_LEVEL
        fun inUse(state: SensorState?) = anySensorNeeds(Feature.SENSOR_LOCATION, state) {
            if (it == sensor) Feature.SENSOR_LOCATION else null
        }
        fun state(on: Boolean, chosen: Boolean) =
            SensorState(on, 15, mapOf(sensor to chosen), null, null, null, null, 0)
        assertTrue(inUse(state(on = true, chosen = true)))
        assertFalse(inUse(state(on = false, chosen = true)))
        assertFalse(inUse(state(on = true, chosen = false)))
        assertFalse(inUse(null))
    }

    @Test
    fun theHomeWiFiCountsWhileTheSensorsNeedItForHttp() {
        fun server(secure: Boolean = false, address: String = "192.168.1.2", ssids: Set<String>? = setOf("a")) =
            ServerInfo().apply {
                serverName = "Home"
                setServerUniqueId("h")
                remoteServerUrl = address
                remoteServerSecure = secure
                setLocalServerSsid(ssids?.let(::LinkedHashSet))
            }
        fun state(sensor: PhoneSensor, on: Boolean = true) =
            SensorState(on, 15, mapOf(sensor to true), ChosenServer("h", "Home"), null, null, null, 0)
        val located = state(PhoneSensor.COORDINATES)
        assertTrue(sensorsUseHomeWifi(located, listOf(server())))
        assertFalse(sensorsUseHomeWifi(located, listOf(server(secure = true))))
        assertTrue(sensorsUseHomeWifi(located, listOf(server(address = "nas.fritz.box"))))
        assertFalse(sensorsUseHomeWifi(located, listOf(server(address = "8.8.8.8"))))
        fun always(localSecure: Boolean) = server(secure = !localSecure, address = "home.example").apply {
            useOnlyLocal = true
            localServerUrl = "192.168.1.2"
            localServerSecure = localSecure
        }
        assertTrue(sensorsUseHomeWifi(located, listOf(always(localSecure = false))))
        assertFalse(sensorsUseHomeWifi(located, listOf(always(localSecure = true))))
        assertFalse(sensorsUseHomeWifi(located, listOf(server(ssids = null))))
        assertFalse(sensorsUseHomeWifi(state(PhoneSensor.COORDINATES, on = false), listOf(server())))
        assertFalse(sensorsUseHomeWifi(state(PhoneSensor.BATTERY_LEVEL), listOf(server())))
        assertFalse(sensorsUseHomeWifi(null, listOf(server())))
    }

    @Test
    fun shouldRestart_namedCases() {
        assertEquals(false, shouldRestart(null, true, true))
        assertEquals(true, shouldRestart(false, true, true))
        assertEquals(false, shouldRestart(false, true, false))
        assertEquals(false, shouldRestart(true, true, true))
        assertEquals(false, shouldRestart(false, false, true))
    }

    @Test
    fun theSensorLocationRowIsOnlyThereWhileALocationSensorIsOn() {
        assertFalse(hasRow(Feature.SENSOR_LOCATION, false))
        assertTrue(hasRow(Feature.SENSOR_LOCATION, true))
        assertTrue(hasRow(Feature.GEOFENCE, false))
        assertFalse(hasRow(Feature.SENSOR_BLUETOOTH, false))
    }
}
