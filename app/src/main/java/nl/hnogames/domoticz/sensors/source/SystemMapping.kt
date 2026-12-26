package nl.hnogames.domoticz.sensors.source

import android.app.usage.UsageStatsManager
import android.os.BatteryManager
import nl.hnogames.domoticz.sensors.SensorEncoder
import nl.hnogames.domoticz.sensors.SensorReading
import nl.hnogames.domoticz.sensors.SensorText
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs

/** As [PhoneMapping], for the battery details and the phone itself. */
object SystemMapping {
    /** No phone charges or drains faster; such a number is in another unit. */
    private const val MOST_WATTS = 200.0

    /** The constant which only newer versions name. */
    private const val BUCKET_RESTRICTED = 45

    fun batteryState(battery: BatteryRaw): SensorReading? = when (battery.status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> SensorText.CHARGING
        BatteryManager.BATTERY_STATUS_DISCHARGING -> SensorText.DISCHARGING
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> SensorText.NOT_CHARGING
        BatteryManager.BATTERY_STATUS_FULL -> SensorText.FULL
        else -> null
    }?.let { SensorReading.Text(it) }

    /** A current of 0 is what phones which do not measure it give. */
    fun batteryPower(microAmperes: Int, millivolts: Int): SensorReading? {
        if (microAmperes == 0 || microAmperes == Int.MIN_VALUE || millivolts <= 0) return null
        val watts = microAmperes.toDouble() * millivolts / 1e9
        return if (abs(watts) > MOST_WATTS) null else SensorReading.Decimal(watts)
    }

    fun chargeTime(millis: Long): SensorReading? =
        if (millis < 0) null else SensorReading.Whole(millis / 60_000 + if (millis % 60_000 >= 30_000) 1 else 0)

    fun cycles(cycles: Int): SensorReading? = if (cycles <= 0) null else SensorReading.Whole(cycles.toLong())

    /** In MB of 1000 kB. */
    fun megabytes(bytes: Long): SensorReading? = if (bytes < 0) null else SensorReading.Decimal(bytes / 1_000_000.0)

    fun memory(kilobytes: Long): SensorReading? = if (kilobytes <= 0) null else megabytes(kilobytes * 1024)

    fun standbyGroup(bucket: Int): SensorReading? = when (bucket) {
        UsageStatsManager.STANDBY_BUCKET_ACTIVE -> SensorText.ACTIVE
        UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> SensorText.WORKING_SET
        UsageStatsManager.STANDBY_BUCKET_FREQUENT -> SensorText.FREQUENT
        UsageStatsManager.STANDBY_BUCKET_RARE -> SensorText.RARE
        BUCKET_RESTRICTED -> SensorText.RESTRICTED
        else -> null
    }?.let { SensorReading.Text(it) }

    fun startedAt(millis: Long, zone: ZoneId): SensorReading? = if (millis <= 0) {
        null
    } else {
        SensorReading.Words.of(LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone).format(SensorEncoder.TIME))
    }
}
