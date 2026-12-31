package nl.hnogames.domoticz.sensors

import android.os.BatteryManager
import nl.hnogames.domoticz.sensors.source.AlarmRaw
import nl.hnogames.domoticz.sensors.source.BatteryRaw
import nl.hnogames.domoticz.sensors.source.MemoryCurrentNote
import nl.hnogames.domoticz.sensors.source.NetworkRaw
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.sensors.source.SystemMapping
import nl.hnogames.domoticz.sensors.source.SystemSource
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

    private val system = FakeSystem()

    private fun sent(sensor: PhoneSensor, reader: SensorReader) =
        reader.read(sensor)?.let { SensorEncoder.encode(sensor, it) }?.let { "${it.nvalue}|${it.svalue}" }

    @Test
    fun eachSensorSendsItsForm() {
        val reader = SensorReader(phone, system, zone = { ZoneOffset.UTC })
        val expected = mapOf(
            PhoneSensor.BATTERY_STATE to "0|Discharging",
            PhoneSensor.BATTERY_POWER to "0|-2.0",
            PhoneSensor.CHARGE_TIME_LEFT to "0|0",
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
        val draining = BatteryManager.BATTERY_STATUS_DISCHARGING
        assertNull(SystemMapping.batteryPower(0, 4000, draining))
        assertNull(SystemMapping.batteryPower(Int.MIN_VALUE, 4000, draining))
        assertNull(SystemMapping.batteryPower(500, -1, draining))
        // milliamperes times a thousand too many
        assertNull(SystemMapping.batteryPower(Int.MAX_VALUE, 4000, draining))
        // milliamperes where microamperes are meant
        assertNull(SystemMapping.batteryPower(-500, 4000, draining))
        assertNull(SystemMapping.batteryPower(9_999, 4000, BatteryManager.BATTERY_STATUS_CHARGING))
        val unknown = SystemMapping.chargeTime(BatteryManager.BATTERY_STATUS_CHARGING, -1) as SensorReading.Whole
        assertEquals(-1L, unknown.value)
        assertNull(SystemMapping.chargeTime(BatteryManager.BATTERY_STATUS_UNKNOWN, -1))
        assertNull(SystemMapping.cycles(0))
        assertNull(SystemMapping.memory(0))
        assertNull(SystemMapping.standbyGroup(50))
        assertNull(SystemMapping.batteryState(BatteryRaw()))
    }

    /** Bucket 5, which Android does not name: without a text the last one would stay in Domoticz. */
    @Test
    fun anAppWithoutBatteryLimitsIsUnrestricted() {
        val reading = SystemMapping.standbyGroup(5) as SensorReading.Text?
        assertEquals("Unrestricted", reading?.value?.sent)
    }

    @Test
    fun theStatusGivesThePowerItsSign() {
        fun watts(current: Int, status: Int) =
            (SystemMapping.batteryPower(current, 4000, status) as SensorReading.Decimal?)?.value
        for (current in listOf(500_000, -500_000)) {
            assertEquals(-2.0, watts(current, BatteryManager.BATTERY_STATUS_DISCHARGING)!!, 0.0)
            assertEquals(2.0, watts(current, BatteryManager.BATTERY_STATUS_CHARGING)!!, 0.0)
        }
        assertEquals(-2.0, watts(-500_000, BatteryManager.BATTERY_STATUS_NOT_CHARGING)!!, 0.0)
        for (status in listOf(BatteryManager.BATTERY_STATUS_FULL, BatteryManager.BATTERY_STATUS_NOT_CHARGING)) {
            assertEquals(0.0, watts(0, status)!!, 0.0)
            assertEquals(0.0, watts(-9_000, status)!!, 0.0)
        }
    }

    @Test
    fun aPhoneWhichNeverToldACurrentGetsNoZero() {
        val note = MemoryCurrentNote()
        var microAmperes = 0
        val full = object : PhoneSource by phone {
            override fun battery() = BatteryRaw(
                level = 100, scale = 100, voltage = 4000, status = BatteryManager.BATTERY_STATUS_FULL,
            )
        }
        val system = object : SystemSource {
            override fun batteryCurrent() = microAmperes
        }
        fun watts() = (SensorReader(full, system, current = note).read(PhoneSensor.BATTERY_POWER)
            as SensorReading.Decimal?)?.value
        assertNull(watts())
        microAmperes = 500_000
        assertEquals(2.0, watts()!!, 0.0)
        microAmperes = 0
        assertEquals(0.0, watts()!!, 0.0)
    }

    @Test
    fun noTimeToGoWhileNotYetFullIsUnknown() {
        val status = BatteryManager.BATTERY_STATUS_CHARGING
        for (millis in listOf(0L, -1L)) {
            val reading = SystemMapping.chargeTime(status, millis)!!
            assertEquals("-1", SensorEncoder.encode(PhoneSensor.CHARGE_TIME_LEFT, reading)!!.svalue)
        }
        assertEquals(0L, (SystemMapping.chargeTime(status, 0, full = true) as SensorReading.Whole).value)
        assertEquals(0L, (SystemMapping.chargeTime(status, -1, full = true) as SensorReading.Whole).value)
        // less than a minute is still not full
        assertEquals("1", SensorEncoder.encode(PhoneSensor.CHARGE_TIME_LEFT, SystemMapping.chargeTime(status, 1_000)!!)!!.svalue)
    }

    @Test
    fun noChargeTimeIsLeftWithoutCharging() {
        val charging = SystemMapping.chargeTime(BatteryManager.BATTERY_STATUS_CHARGING, 90_000)!!
        assertEquals("2", SensorEncoder.encode(PhoneSensor.CHARGE_TIME_LEFT, charging)!!.svalue)
        val statuses = listOf(
            BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING,
            BatteryManager.BATTERY_STATUS_FULL,
        )
        for (status in statuses) {
            val reading = SystemMapping.chargeTime(status, -1)!!
            assertEquals("0", SensorEncoder.encode(PhoneSensor.CHARGE_TIME_LEFT, reading)!!.svalue)
        }
        fun due(old: String, new: String) =
            SendPlan.due(PhoneSensor.CHARGE_TIME_LEFT, Sent(0, old, 0), SensorValue(0, new), 1)
        assertEquals(SendPlan.Due.CHANGED, due("3", "0"))
        assertNull(due("0", "0"))
        // to and from "not known", however near the numbers are
        assertEquals(SendPlan.Due.CHANGED, due("0", "-1"))
        assertEquals(SendPlan.Due.CHANGED, due("3", "-1"))
        assertEquals(SendPlan.Due.CHANGED, due("-1", "2"))
        assertEquals(SendPlan.Due.CHANGED, due("-1", "0"))
        assertNull(due("-1", "-1"))
        // a first few minutes are no change between known and unknown: the threshold holds
        assertNull(due("0", "3"))
    }

    @Test
    fun aTinyDrainIsNotSentAsMinusZero() {
        val reading = SensorReading.Decimal(-0.04)
        assertEquals("0.0", SensorEncoder.encode(PhoneSensor.BATTERY_POWER, reading)!!.svalue)
    }

    @Test
    fun aProfileOfUnknownKindSaysNothing() {
        assertEquals(true, SystemMapping.workProfile(listOf(null, true)))
        assertNull(SystemMapping.workProfile(listOf(false, null)))
        assertEquals(false, SystemMapping.workProfile(listOf(false, false)))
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
