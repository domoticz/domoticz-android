package nl.hnogames.domoticz.sensors

import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionRegistry
import nl.hnogames.domoticz.sensors.source.AlarmRaw
import nl.hnogames.domoticz.sensors.source.BatteryRaw
import nl.hnogames.domoticz.sensors.source.NetworkRaw
import nl.hnogames.domoticz.sensors.source.NetworkSource
import nl.hnogames.domoticz.sensors.source.PhoneMapping
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.SensorReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneStateSensorTest {
    private fun asked(feature: Feature, sdk: Int): List<String> {
        val spec = PermissionRegistry.specFor(feature, sdk)
        return spec.foreground + listOfNotNull(spec.background)
    }

    @Test
    fun thePhonePermissionIsNeverAskedBelowAndroid10() {
        // DeviceUtils.getLegacyDeviceId reads the IMEI there once it is granted
        for (sdk in 26..28) {
            for (feature in Feature.values()) {
                assertTrue("$feature $sdk", PermissionRegistry.PHONE_STATE !in asked(feature, sdk))
            }
        }
        PhoneSensor.values()
            .filter { it.feature == Feature.SENSOR_PHONE || it.feature == Feature.SENSOR_NETWORK_TYPE }
            .forEach { assertTrue(it.name, it.minApi >= 29) }
    }

    @Test
    fun theNetworkTypeAsksNothingFromAndroid13() {
        for (sdk in 29..32) {
            assertEquals(listOf(PermissionRegistry.PHONE_STATE), asked(Feature.SENSOR_NETWORK_TYPE, sdk))
        }
        for (sdk in 33..37) assertEquals(emptyList<String>(), asked(Feature.SENSOR_NETWORK_TYPE, sdk))
        for (sdk in 29..37) assertEquals(listOf(PermissionRegistry.PHONE_STATE), asked(Feature.SENSOR_PHONE, sdk))
    }

    @Test
    fun noSecondSimIsToldAndAnUnreadableOneIsNot() {
        fun told(operator: String?): String? {
            val phone = object : PhoneSource {
                override fun battery(): BatteryRaw? = null
                override fun network(): NetworkRaw? = null
                override fun freeBytes(): Long? = null
                override fun ringerMode(): Int? = null
                override fun interruptionFilter(): Int? = null
                override fun powerSaving(): Boolean? = null
                override fun nextAlarm(): AlarmRaw? = null
            }
            val network = object : NetworkSource {
                override fun secondSimOperator() = operator
            }
            val sensor = PhoneSensor.SIM_2_OPERATOR
            return SensorReader(phone, network = network).read(sensor)?.let { SensorEncoder.encode(sensor, it) }?.svalue
        }
        assertEquals("None", told(""))
        assertNull(told(null))
        assertEquals("Carrier", told("Carrier"))
    }

    @Test
    fun callStatesAreTold() {
        fun told(state: Int) = (PhoneMapping.callState(state) as SensorReading.Text?)?.value?.sent
        assertEquals("Idle", told(TelephonyManager.CALL_STATE_IDLE))
        assertEquals("Ringing", told(TelephonyManager.CALL_STATE_RINGING))
        assertEquals("In call", told(TelephonyManager.CALL_STATE_OFFHOOK))
        assertNull(told(7))
    }

    @Test
    fun theCallReceiverIsOnOnlyWhileTheSensorIsSent() {
        val on = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val off = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        assertEquals(on, CallStateReceiver.change(wanted = true, current = off))
        assertNull(CallStateReceiver.change(wanted = true, current = on))
        assertEquals(off, CallStateReceiver.change(wanted = false, current = on))
        assertNull(CallStateReceiver.change(wanted = false, current = off))

        val sensor = PhoneSensor.CALL_STATE
        val state = SensorState(true, 15, mapOf(sensor to true), null, null, null, null, 0)
        assertTrue(SensorEvent.sends(state, sensor, paused = false))
        assertTrue(!SensorEvent.sends(state, sensor, paused = true))
    }

    @Test
    fun networkTypesAreToldByGeneration() {
        fun told(type: Int) = (PhoneMapping.networkType(type) as SensorReading.Text?)?.value?.sent
        assertEquals("None", told(TelephonyManager.NETWORK_TYPE_UNKNOWN))
        assertEquals("2G", told(TelephonyManager.NETWORK_TYPE_EDGE))
        assertEquals("3G", told(TelephonyManager.NETWORK_TYPE_HSPAP))
        assertEquals("4G", told(TelephonyManager.NETWORK_TYPE_LTE))
        assertEquals("5G", told(TelephonyManager.NETWORK_TYPE_NR))
        assertNull(told(TelephonyManager.NETWORK_TYPE_IWLAN))
    }
}
