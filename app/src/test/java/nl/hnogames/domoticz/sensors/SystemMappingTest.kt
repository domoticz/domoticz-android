package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.AlarmRaw
import nl.hnogames.domoticz.sensors.source.BatteryRaw
import nl.hnogames.domoticz.sensors.source.NetworkRaw
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.sensors.source.SystemMapping
import nl.hnogames.domoticz.sensors.source.SystemSource
import nl.hnogames.domoticz.sensors.source.Traffic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class SystemMappingTest {
    private val phone = object : PhoneSource {
        override fun battery() = BatteryRaw(status = 3, voltage = 4000, cycles = 12)

        override fun network(): NetworkRaw? = null
        override fun freeBytes(): Long? = null
        override fun ringerMode(): Int? = null
        override fun interruptionFilter(): Int? = null
        override fun powerSaving(): Boolean? = null
        override fun nextAlarm(): AlarmRaw? = null
    }

    private val system = object : SystemSource {
        override fun batteryCurrent() = -500_000
        override fun chargeTime() = 90_000L
        override fun androidVersion() = "16"
        override fun securityPatch() = "2026-12-05"
        override fun appVersion() = "9.9"
        override fun traffic(traffic: Traffic) = if (traffic == Traffic.MOBILE_SENT) -1L else 1_500_000L
        override fun memory() = 1000L
        override fun appInactive() = false
        override fun standbyBucket() = 10
        override fun startedAt() = 60_000L
        override fun workProfile() = true
        override fun cardFreeBytes() = 2_500_000_000L
    }

    private fun sent(sensor: PhoneSensor, reader: SensorReader) =
        reader.read(sensor)?.let { SensorEncoder.encode(sensor, it) }?.let { "${it.nvalue}|${it.svalue}" }

    @Test
    fun eachSensorSendsItsForm() {
        val reader = SensorReader(phone, system) { ZoneOffset.UTC }
        val expected = mapOf(
            PhoneSensor.BATTERY_STATE to "0|Discharging",
            PhoneSensor.BATTERY_POWER to "0|-2.0",
            PhoneSensor.CHARGE_TIME_LEFT to "0|2",
            PhoneSensor.BATTERY_CYCLES to "0|12",
            PhoneSensor.ANDROID_VERSION to "0|16",
            PhoneSensor.SECURITY_PATCH to "0|2026-12-05",
            PhoneSensor.APP_VERSION to "0|9.9",
            PhoneSensor.APP_DATA_RECEIVED to "0|1.5",
            PhoneSensor.APP_DATA_SENT to "0|1.5",
            PhoneSensor.APP_MEMORY to "0|1.0",
            PhoneSensor.APP_INACTIVE to "0|",
            PhoneSensor.APP_STANDBY_GROUP to "0|Active",
            PhoneSensor.LAST_RESTART to "0|1970-01-01 00:01",
            PhoneSensor.TIME_ZONE to "0|Z",
            PhoneSensor.WORK_PROFILE to "1|",
            PhoneSensor.FREE_MEMORY_CARD_STORAGE to "0|2.5",
            PhoneSensor.MOBILE_DATA_RECEIVED to "0|1.5",
            PhoneSensor.MOBILE_DATA_SENT to null,
            PhoneSensor.TOTAL_DATA_RECEIVED to "0|1.5",
            PhoneSensor.TOTAL_DATA_SENT to "0|1.5",
        )
        expected.forEach { (sensor, value) -> assertEquals(sensor.name, value, sent(sensor, reader)) }
    }

    @Test
    fun whatThePhoneDoesNotTellIsNotSent() {
        val reader = SensorReader(phone)
        for (sensor in listOf(PhoneSensor.BATTERY_POWER, PhoneSensor.APP_VERSION, PhoneSensor.MOBILE_DATA_SENT)) {
            assertNull(sensor.name, reader.read(sensor))
        }
        assertNull(SystemMapping.batteryPower(0, 4000))
        assertNull(SystemMapping.batteryPower(Int.MIN_VALUE, 4000))
        assertNull(SystemMapping.batteryPower(500, -1))
        // milliamperes times a thousand too many
        assertNull(SystemMapping.batteryPower(Int.MAX_VALUE, 4000))
        assertNull(SystemMapping.chargeTime(-1))
        assertNull(SystemMapping.cycles(0))
        assertNull(SystemMapping.memory(0))
        assertNull(SystemMapping.standbyGroup(50))
        assertNull(SystemMapping.batteryState(BatteryRaw()))
    }

    @Test
    fun theRestartTimeIsNotSentAgainWhenItOnlyDrifts() {
        fun due(new: String) = SendPlan.isDue(
            PhoneSensor.LAST_RESTART, Sent(0, "2026-12-01 10:00", 0), SensorValue(0, new), 1,
        )
        assertEquals(false, due("2026-12-01 09:58"))
        assertEquals(false, due("2026-12-01 10:02"))
        assertEquals(true, due("2026-12-01 10:03"))
        assertEquals(true, due("unreadable"))
    }
}
