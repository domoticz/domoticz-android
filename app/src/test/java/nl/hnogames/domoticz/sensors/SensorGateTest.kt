package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorGateTest {
    private val all = PhoneFacts(permission = true, precise = true, background = true, locationOn = true)
    private val location = SensorNeeds(location = true)

    private fun block(
        needs: SensorNeeds = location, consent: Boolean = true, phone: PhoneFacts = all,
        address: AddressVerdict = AddressVerdict.SAFE,
    ) = SensorGate.block(needs, GateFacts(consent, phone, address))

    @Test
    fun eachBlockAlone() {
        assertNull(block())
        assertEquals(SensorBlock.CONSENT, block(consent = false))
        assertEquals(SensorBlock.PERMISSION, block(phone = all.copy(permission = false)))
        assertEquals(SensorBlock.PRECISE, block(phone = all.copy(precise = false)))
        assertEquals(SensorBlock.BACKGROUND, block(phone = all.copy(background = false)))
        assertEquals(SensorBlock.LOCATION_OFF, block(phone = all.copy(locationOn = false)))
        assertEquals(SensorBlock.NOT_SECURE, block(address = AddressVerdict.NOT_SECURE))
        assertEquals(SensorBlock.ADDRESS_UNKNOWN, block(address = AddressVerdict.UNKNOWN))
    }

    @Test
    fun theOneToSolveFirstIsSaid() {
        val none = PhoneFacts()
        val unsafe = AddressVerdict.NOT_SECURE
        assertEquals(SensorBlock.CONSENT, block(consent = false, phone = none, address = unsafe))
        assertEquals(SensorBlock.PERMISSION, block(phone = none, address = unsafe))
        assertEquals(SensorBlock.PRECISE, block(phone = PhoneFacts(permission = true), address = unsafe))
        assertEquals(SensorBlock.BACKGROUND, block(phone = all.copy(background = false, locationOn = false)))
        assertEquals(SensorBlock.LOCATION_OFF, block(phone = all.copy(locationOn = false), address = unsafe))
        assertEquals(SensorBlock.NOT_HOME, block(address = AddressVerdict.NOT_HOME))
        assertEquals(SensorBlock.VPN, block(address = AddressVerdict.VPN))
        assertEquals(SensorBlock.NO_HOME_WIFI, block(address = AddressVerdict.NO_HOME_WIFI))
    }

    @Test
    fun otherSensorsNeedOnlyTheirOwnPermission() {
        val nothing = PhoneFacts()
        assertNull(block(SensorNeeds(), false, nothing, AddressVerdict.NOT_SECURE))
        val feature = SensorNeeds(feature = Feature.LOCAL_NETWORK)
        assertEquals(SensorBlock.PERMISSION, block(feature, false, nothing))
        assertNull(block(feature, false, PhoneFacts(permission = true), AddressVerdict.UNKNOWN))
    }

    @Test
    fun onlyTheLocationSensorsAreHeldByTheGate() {
        assertEquals(
            setOf(
                PhoneSensor.COORDINATES, PhoneSensor.DISTANCE_HOME, PhoneSensor.AT_HOME, PhoneSensor.CURRENT_PLACE,
                PhoneSensor.ADDRESS,
            ),
            PhoneSensor.values().filter { it.location }.toSet(),
        )
        val located = SensorNeeds(location = true, feature = Feature.SENSOR_LOCATION)
        PhoneSensor.values().forEach {
            val expected = when {
                it.location -> located
                it == PhoneSensor.BLUETOOTH_DEVICES -> SensorNeeds(feature = Feature.SENSOR_BLUETOOTH)
                it == PhoneSensor.NETWORK_TYPE -> SensorNeeds(feature = Feature.SENSOR_NETWORK_TYPE)
                it == PhoneSensor.SIM_2_OPERATOR || it == PhoneSensor.CALL_STATE -> SensorNeeds(feature = Feature.SENSOR_PHONE)
                it == PhoneSensor.CAR_ODOMETER -> SensorNeeds(feature = Feature.SENSOR_CAR_MILEAGE)
                it.group == SensorCategory.CAR && it != PhoneSensor.ANDROID_AUTO ->
                    SensorNeeds(feature = Feature.SENSOR_CAR_FUEL)
                it.group == SensorCategory.MOVEMENT -> SensorNeeds(feature = Feature.SENSOR_ACTIVITY)
                it == PhoneSensor.STEPS_TODAY -> SensorNeeds(health = HealthKind.STEPS)
                else -> SensorNeeds()
            }
            assertEquals(it.name, expected, it.needs)
        }
    }

    @Test
    fun aConsentCountsForItsServerAndTheWarningOfNow() {
        fun server(name: String, id: String) = ServerInfo().apply {
            serverName = name
            setServerUniqueId(id)
        }
        val home = server("Home", "h")
        val office = server("Office", "o")
        val servers = listOf(home, office)
        val consent = Consent(SensorGate.CONSENT_VERSION, "h", "Home", 1)
        home.remoteServerUrl = "home.example"
        assertFalse(SensorGate.consented(consent, home, servers))
        val agreedPort = home.remoteServerPort
        val agreed = consent.copy(hosts = SensorGate.hosts(home))
        assertTrue(SensorGate.consented(agreed, home, servers))
        home.remoteServerUrl = "HOME.example/domoticz"
        assertTrue(SensorGate.consented(agreed, home, servers))
        home.remoteServerUrl = "https://home.example"
        assertTrue(SensorGate.consented(agreed, home, servers))
        // stored before the ports counted: asked again
        assertFalse(SensorGate.consented(consent.copy(hosts = setOf("home.example")), home, servers))
        home.remoteServerPort = "8081"
        assertFalse(SensorGate.consented(agreed, home, servers))
        home.remoteServerPort = agreedPort
        home.remoteServerUrl = "other.example"
        assertFalse(SensorGate.consented(agreed, home, servers))
        home.remoteServerUrl = ""
        assertTrue(SensorGate.consented(consent, home, servers))
        assertFalse(SensorGate.consented(consent, office, servers))
        assertFalse(SensorGate.consented(consent.copy(version = SensorGate.CONSENT_VERSION - 1), home, servers))
        assertFalse(SensorGate.consented(null, home, servers))
    }

    @Test
    fun aHealthSensorNeedsItsConsentItsPermissionAndASafeAddress() {
        val health = SensorNeeds(health = HealthKind.STEPS)
        val permitted = PhoneFacts(permission = true, background = true, healthApp = true)
        assertNull(block(health, phone = permitted))
        // nothing known is nothing allowed
        assertEquals(SensorBlock.HEALTH_APP, block(health, phone = PhoneFacts()))
        assertEquals(SensorBlock.HEALTH_CONSENT, block(health, consent = false, phone = permitted))
        assertEquals(SensorBlock.HEALTH_PERMISSION, block(health, phone = permitted.copy(permission = false)))
        assertEquals(SensorBlock.HEALTH_BACKGROUND, block(health, phone = permitted.copy(background = false)))
        assertNull(block(health, phone = permitted, address = AddressVerdict.SAFE))
        assertEquals(SensorBlock.NOT_SECURE, block(health, phone = permitted, address = AddressVerdict.NOT_SECURE))
        assertEquals(SensorBlock.NOT_HOME, block(health, phone = permitted, address = AddressVerdict.NOT_HOME))
    }
}
