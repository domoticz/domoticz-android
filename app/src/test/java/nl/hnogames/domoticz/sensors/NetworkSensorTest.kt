package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.NetworkMapping
import nl.hnogames.domoticz.sensors.source.HostAddress
import nl.hnogames.domoticz.sensors.source.AlarmRaw
import nl.hnogames.domoticz.sensors.source.BatteryRaw
import nl.hnogames.domoticz.sensors.source.Motion
import nl.hnogames.domoticz.sensors.source.MotionSource
import nl.hnogames.domoticz.sensors.source.NetworkRaw
import nl.hnogames.domoticz.sensors.source.NetworkSource
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.sensors.source.WifiRaw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class NetworkSensorTest {
    private class Phone : PhoneSource {
        override fun battery(): BatteryRaw? = null
        override fun network(): NetworkRaw? = null
        override fun freeBytes(): Long? = null
        override fun ringerMode(): Int? = null
        override fun interruptionFilter(): Int? = null
        override fun powerSaving(): Boolean? = null
        override fun nextAlarm(): AlarmRaw? = null
    }

    private class Radios(
        var wifi: WifiRaw = WifiRaw(866, 5180, -58),
        var addresses: List<String> = listOf("127.0.0.1", "169.254.1.2", "192.168.1.7", "fe80::1", "fd00::2", "2001:db8::3"),
        var signals: List<Int> = listOf(Int.MAX_VALUE, -97),
        var car: Int = 2,
    ) : NetworkSource {
        override fun bluetoothOn() = true
        override fun wifiOn() = false
        override fun wifi() = wifi
        override fun addresses() = addresses.map { HostAddress(InetAddress.getByName(it)) }
        override fun operatorName() = "KPN"
        override fun mobileDataOn() = true
        override fun dataRoamingOn() = false
        override fun mobileSignals() = signals
        override fun carConnection() = car
    }

    private class Motions(val values: MutableMap<Motion, Float>) : MotionSource {
        val prepared = ArrayList<Set<Motion>>()
        override fun prepare(motions: Set<Motion>) {
            prepared += motions
        }

        override fun value(motion: Motion) = values[motion]
    }

    private val radios = Radios()
    private val motions = Motions(
        mutableMapOf(Motion.LIGHT to 119.6f, Motion.PRESSURE to 1013.24f, Motion.PROXIMITY to 5f, Motion.HINGE to 90f),
    )
    private val reader = SensorReader(Phone(), network = radios, motion = motions)

    private fun sent(sensor: PhoneSensor, from: SensorReader = reader) =
        from.read(sensor)?.let { SensorEncoder.encode(sensor, it) }?.let { "${it.nvalue}|${it.svalue}" }

    private val added = PhoneSensor.values().filter { it.ordinal in PhoneSensor.BLUETOOTH.ordinal..PhoneSensor.FOLD_STATE.ordinal && !it.car }

    @Test
    fun eachSensorSendsItsValue() {
        assertEquals(
            listOf(
                "1|", "0|", "0|866", "0|5180", "0|-58", "0|192.168.1.7", "0|2001:db8:0:0:0:0:0:3", "0|KPN", "1|", "0|",
                "0|-97", "0|120", "0|1013.2;1", "0|5", "1|", "0|Half open",
            ),
            added.map { sent(it) },
        )
    }

    @Test
    fun aPhoneWhichTellsNothingSendsNothingAndNeverAZero() {
        val silent = SensorReader(Phone())
        for (sensor in added) assertNull(sensor.name, sent(sensor, silent))
    }

    @Test
    fun whatDoesNotMakeSenseIsNotSent() {
        radios.wifi = WifiRaw(-1, -1, -127)
        radios.addresses = listOf("127.0.0.1", "fe80::1")
        radios.signals = listOf(Int.MAX_VALUE, 0)
        motions.values.putAll(Motion.values().map { it to Float.NaN })
        for (sensor in listOf(
            PhoneSensor.WIFI_SPEED, PhoneSensor.WIFI_FREQUENCY, PhoneSensor.WIFI_SIGNAL, PhoneSensor.IP_ADDRESS,
            PhoneSensor.IPV6_ADDRESS, PhoneSensor.MOBILE_SIGNAL, PhoneSensor.LIGHT, PhoneSensor.AIR_PRESSURE,
            PhoneSensor.PROXIMITY, PhoneSensor.FOLD_STATE,
        )) assertNull(sensor.name, sent(sensor))
        motions.values[Motion.PRESSURE] = 0f
        motions.values[Motion.LIGHT] = -1f
        assertNull(sent(PhoneSensor.AIR_PRESSURE))
        assertNull(sent(PhoneSensor.LIGHT))
    }

    @Test
    fun theEndsOfTheRanges() {
        motions.values[Motion.LIGHT] = 0f
        assertEquals("0|0", sent(PhoneSensor.LIGHT))
        for ((angle, text) in listOf(0f to "Closed", 29f to "Closed", 30f to "Half open", 150f to "Open", 360f to "Open")) {
            motions.values[Motion.HINGE] = angle
            assertEquals("0|$text", sent(PhoneSensor.FOLD_STATE))
        }
        radios.car = 0
        assertEquals("0|", sent(PhoneSensor.ANDROID_AUTO))
        radios.addresses = listOf("fd00::2")
        assertEquals("0|fd00:0:0:0:0:0:0:2", sent(PhoneSensor.IPV6_ADDRESS))
    }

    @Test
    fun theSameIpv6AddressIsSentAsLongAsTheNetworkKeepsIt() {
        fun chosen(vararg addresses: Pair<String, Int>): String? {
            val list = addresses.map { HostAddress(InetAddress.getByName(it.first), it.second) }
            val one = NetworkMapping.ipv6(list)
            assertEquals((one as SensorReading.Words?)?.text, (NetworkMapping.ipv6(list.reversed()) as SensorReading.Words?)?.text)
            return (one as SensorReading.Words?)?.text
        }
        val temporary = 0x01
        val deprecated = 0x20
        assertEquals("2001:db8:0:0:0:0:0:9", chosen("2001:db8::1" to temporary, "2001:db8::9" to 0))
        assertEquals("2001:db8:0:0:0:0:0:9", chosen("2001:db8::1" to deprecated, "2001:db8::9" to 0))
        assertEquals("2001:db8:0:0:0:0:0:1", chosen("2001:db8::1" to temporary))
        assertNull(chosen("2001:db8::1" to deprecated))
        assertEquals("2001:db8:0:0:0:0:0:3", chosen("fd00::2" to 0, "2001:db8::4" to 0, "2001:db8::3" to 0))
    }

    @Test
    fun theListenerSensorsAreReadTogether() {
        reader.prepare(PhoneSensor.values().toList())
        reader.prepare(listOf(PhoneSensor.BATTERY_LEVEL))
        assertEquals(listOf(Motion.values().toSet()), motions.prepared)
    }

    @Test
    fun lightHasToMoveByATenth() {
        val last = Sent(0, "1000", 0)
        assertNull(SendPlan.due(PhoneSensor.LIGHT, last, SensorValue(0, "1099"), 1))
        assertTrue(SendPlan.due(PhoneSensor.LIGHT, last, SensorValue(0, "1100"), 1) != null)
    }
}
