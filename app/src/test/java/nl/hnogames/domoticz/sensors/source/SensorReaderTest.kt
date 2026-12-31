package nl.hnogames.domoticz.sensors.source

import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class SensorReaderTest {
    private class Phone : PhoneSource {
        var battery: BatteryRaw? = null
        var network: NetworkRaw? = null
        var bytes: Long? = null
        var ringer: Int? = null
        var filter: Int? = null
        var saving: Boolean? = null
        var alarm: AlarmRaw? = null
        var fails = false

        private fun <T> value(value: T): T = if (fails) throw SecurityException() else value

        override fun battery() = value(battery)
        override fun network() = value(network)
        override fun freeBytes() = value(bytes)
        override fun ringerMode() = value(ringer)
        override fun interruptionFilter() = value(filter)
        override fun powerSaving() = value(saving)
        override fun nextAlarm() = value(alarm)
    }

    private val phone = Phone()
    private val reader = SensorReader(phone) { ZoneOffset.ofHours(1) }

    /** What would be sent, as "nvalue|svalue". */
    private fun read(sensor: PhoneSensor): String? =
        reader.read(sensor)?.let { SensorEncoder.encode(sensor, it) }?.let { "${it.nvalue}|${it.svalue}" }

    private fun battery(sensor: PhoneSensor, raw: BatteryRaw): String? {
        phone.battery = raw
        return read(sensor)
    }

    private fun watched(link: FakeWatch, kept: MutableList<WatchState> = mutableListOf()) =
        SensorReader(phone, watch = RunWatch(link) { kept += it })

    private val watchSensors = PhoneSensor.values().filter { it.watch }

    private fun SensorReader.all() = watchSensors.map { sensor ->
        read(sensor)?.let { SensorEncoder.encode(sensor, it) }?.let { "${it.nvalue}|${it.svalue}" }
    }

    @Test
    fun theAnswerOfTheWatchGivesItsSensorsAndIsAskedForOnce() {
        val link = FakeWatch()
        val kept = mutableListOf<WatchState>()
        val reader = watched(link, kept)
        reader.prepare(watchSensors)
        reader.prepare(watchSensors)
        assertEquals(listOf("0|80", "1|", "0|", "1|"), reader.all())
        assertEquals(1, link.looked)
        assertEquals(1, link.asked)
        assertNull(kept.last().status)
    }

    @Test
    fun theConnectionAloneDoesNotWakeTheWatch() {
        val link = FakeWatch()
        val reader = watched(link)
        reader.prepare(listOf(PhoneSensor.WATCH_CONNECTED))
        assertEquals(0, link.asked)
        // one which is wanted later in the same run
        reader.prepare(watchSensors)
        assertEquals(1, link.asked)
        assertEquals(1, link.looked)
    }

    @Test
    fun aWatchWhichGivesNothingSaysWhyAndOnlyTheConnectionIsTold() {
        fun told(change: FakeWatch.() -> Unit): Pair<List<String?>, WatchStatus?> {
            val reader = watched(FakeWatch().apply(change))
            reader.prepare(watchSensors)
            return reader.all() to reader.watchState()!!.status
        }
        val connected = listOf(null, null, null, "1|")
        assertEquals(listOf(null, null, null, "0|") to WatchStatus.NO_WATCH, told { nodes = emptySet() })
        // a failed look: it is not known whether there is a watch
        assertEquals(listOf(null, null, null, null) to WatchStatus.NO_REPLY, told { nodes = null })
        assertEquals(connected to WatchStatus.NO_APP, told { capable = emptySet() })
        assertEquals(connected to WatchStatus.NO_REPLY, told { capable = null })
        assertEquals(connected to WatchStatus.NO_REPLY, told { reply = null })
        assertEquals(connected to WatchStatus.PHONE_OLD, told { reply = "{\"v\":2}".toByteArray() })
        assertEquals(connected to WatchStatus.NO_APP, told { reply = "x".toByteArray() })
    }

    @Test
    fun anAnswerWithoutTheWristSaysSo() {
        val reader = watched(FakeWatch().apply { reply = """{"v":1,"battery":80}""".toByteArray() })
        reader.prepare(watchSensors)
        assertEquals(WatchStatus.NO_WRIST, reader.watchState()!!.status)
        assertEquals(listOf("0|80", null, null, "1|"), reader.all())
    }

    @Test
    fun ofMoreWatchesWithTheAppTheSameOneIsAsked() {
        val link = FakeWatch().apply {
            nodes = linkedSetOf("c", "b", "a")
            capable = linkedSetOf("c", "b")
        }
        watched(link).prepare(watchSensors)
        assertEquals("b", link.node)
    }

    @Test
    fun aPageNeverAsksTheWatch() {
        val reader = SensorReader(phone, watch = LastRunWatch)
        LastRunWatch.clear()
        reader.prepare(watchSensors)
        assertEquals(listOf(null, null, null, null), reader.all())
    }

    @Test
    fun aMethodWhichThePhoneLacksIsNoReading() {
        val lacking = object : PhoneSource by phone {
            override fun freeBytes(): Long? = throw NoSuchMethodError()
        }
        assertNull(SensorReader(lacking).read(PhoneSensor.FREE_STORAGE))
    }

    @Test
    fun aPhoneWithoutABatteryReportsNothingOfOne() {
        val raw = BatteryRaw(
            level = 0, scale = 100, status = 3, plugged = 0, temperature = 0, health = 2, present = false,
        )
        for (sensor in listOf(
            PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING, PhoneSensor.CHARGER, PhoneSensor.BATTERY_TEMPERATURE,
            PhoneSensor.BATTERY_HEALTH,
        )) assertNull(sensor.id, battery(sensor, raw))
    }

    @Test
    fun theLevelIsAPercentageOfTheScale() {
        assertEquals("0|83", battery(PhoneSensor.BATTERY_LEVEL, BatteryRaw(level = 83, scale = 100)))
        assertEquals("0|50", battery(PhoneSensor.BATTERY_LEVEL, BatteryRaw(level = 100, scale = 200)))
        assertEquals("0|100", battery(PhoneSensor.BATTERY_LEVEL, BatteryRaw(level = 101, scale = 100)))
        assertNull(battery(PhoneSensor.BATTERY_LEVEL, BatteryRaw(level = 83, scale = 0)))
        assertNull(battery(PhoneSensor.BATTERY_LEVEL, BatteryRaw(scale = 100)))
        assertNull(battery(PhoneSensor.BATTERY_LEVEL, BatteryRaw(level = 83)))
    }

    @Test
    fun chargingAndChargerFollowAndroidsNumbers() {
        // status: 1 unknown, 2 charging, 3 discharging, 4 not charging, 5 full
        val charging = mapOf(2 to "1|", 3 to "0|", 4 to "0|", 1 to null, 42 to null, MISSING to null)
        for ((status, sent) in charging) assertEquals(sent, battery(PhoneSensor.CHARGING, BatteryRaw(status = status)))
        assertEquals("1|", battery(PhoneSensor.CHARGING, BatteryRaw(status = 5, plugged = 1)))
        assertEquals("0|", battery(PhoneSensor.CHARGING, BatteryRaw(status = 5, plugged = 0)))
        assertNull(battery(PhoneSensor.CHARGING, BatteryRaw(status = 5)))

        val chargers = mapOf(
            0 to "0|None", 1 to "0|AC", 2 to "0|USB", 4 to "0|Wireless", 8 to "0|Dock", 16 to null, MISSING to null,
        )
        for ((plugged, sent) in chargers) assertEquals(sent, battery(PhoneSensor.CHARGER, BatteryRaw(plugged = plugged)))
    }

    @Test
    fun temperatureAndHealth() {
        assertEquals("0|31.5", battery(PhoneSensor.BATTERY_TEMPERATURE, BatteryRaw(temperature = 315)))
        assertEquals("0|0.0", battery(PhoneSensor.BATTERY_TEMPERATURE, BatteryRaw(temperature = 0)))
        assertNull(battery(PhoneSensor.BATTERY_TEMPERATURE, BatteryRaw()))
        val health = mapOf(
            1 to "0|Unknown", 2 to "0|Good", 3 to "0|Overheated", 4 to "0|Dead", 5 to "0|Over voltage",
            6 to "0|Failure", 7 to "0|Cold", 42 to "0|Unknown", MISSING to null,
        )
        for ((raw, sent) in health) assertEquals(sent, battery(PhoneSensor.BATTERY_HEALTH, BatteryRaw(health = raw)))
    }

    @Test
    fun theConnectionIsThatBelowAVpnWhereKnown() {
        fun connection(network: NetworkRaw?): String? {
            phone.network = network
            return read(PhoneSensor.CONNECTION)
        }
        assertEquals("0|Wi-Fi", connection(NetworkRaw(wifi = true)))
        assertEquals("0|Mobile data", connection(NetworkRaw(mobile = true)))
        assertEquals("0|Ethernet", connection(NetworkRaw(ethernet = true)))
        assertEquals("0|Other", connection(NetworkRaw()))
        assertNull(connection(null))
    }

    @Test
    fun storageSoundAndPower() {
        phone.bytes = 48_240_000_000
        assertEquals("0|48.2", read(PhoneSensor.FREE_STORAGE))
        phone.bytes = -1
        assertNull(read(PhoneSensor.FREE_STORAGE))
        for ((mode, sent) in mapOf(0 to "0|Silent", 1 to "0|Vibrate", 2 to "0|Normal", 3 to null)) {
            phone.ringer = mode
            assertEquals(sent, read(PhoneSensor.RINGER))
        }
        for ((filter, sent) in mapOf(0 to null, 1 to "0|", 2 to "1|", 3 to "1|", 4 to "1|", 5 to null)) {
            phone.filter = filter
            assertEquals(sent, read(PhoneSensor.DO_NOT_DISTURB))
        }
        phone.saving = true
        assertEquals("1|", read(PhoneSensor.POWER_SAVING))
    }

    @Test
    fun theNextAlarmIsInThePhonesTime() {
        phone.alarm = AlarmRaw(0)
        assertEquals("0|1970-01-01 01:00", read(PhoneSensor.NEXT_ALARM))
        phone.alarm = AlarmRaw(null)
        assertEquals("0|None", read(PhoneSensor.NEXT_ALARM))
    }

    @Test
    fun whatCannotBeReadIsNull() {
        // the time zone comes from Java, not from the phone's services
        val asked = PhoneSensor.values().filter { it != PhoneSensor.TIME_ZONE }
        for (sensor in asked) assertNull(sensor.id, read(sensor))
        phone.fails = true
        for (sensor in asked) assertNull(sensor.id, read(sensor))
    }
}
