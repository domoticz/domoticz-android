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

    /** Android's hidden STANDBY_BUCKET_EXEMPTED: battery use is not restricted. */
    private const val BUCKET_EXEMPTED = 5

    /** The constant which only newer versions name. */
    private const val BUCKET_RESTRICTED = 45

    fun batteryState(battery: BatteryRaw): SensorReading? = when (battery.status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> SensorText.CHARGING
        BatteryManager.BATTERY_STATUS_DISCHARGING -> SensorText.DISCHARGING
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> SensorText.NOT_CHARGING
        BatteryManager.BATTERY_STATUS_FULL -> SensorText.FULL
        else -> null
    }?.let { SensorReading.Text(it) }

    /**
     * The smallest current which is taken for one. A phone which uses any power draws more than 10 mA, so a smaller
     * number is in milliamperes, or says that the phone does not measure it.
     */
    private const val LEAST_MICRO_AMPERES = 10_000

    /** Whether [microAmperes] shows that the phone measures its current. */
    fun measures(microAmperes: Int): Boolean =
        microAmperes != Int.MIN_VALUE && abs(microAmperes.toLong()) >= LEAST_MICRO_AMPERES

    /**
     * Positive while the battery charges, negative while it drains. Phones differ in the sign of their current, so the
     * [status] decides it: discharging is negative, charging positive. A drain on a weak charger then shows as positive
     * too, as nothing tells which sign this phone uses. With another status the phone's own sign stays.
     *
     * A full or not charging battery with next to no current gives 0, so that the last charging power does not stay.
     * Else a current of 0 is what phones which do not measure it give, and so is this one until [measured]: it would get
     * a device which only ever shows 0.
     */
    fun batteryPower(microAmperes: Int, millivolts: Int, status: Int, measured: Boolean = true): SensorReading? {
        if (microAmperes == Int.MIN_VALUE || millivolts <= 0) return null
        if (abs(microAmperes) < LEAST_MICRO_AMPERES) {
            val idle = status == BatteryManager.BATTERY_STATUS_FULL ||
                status == BatteryManager.BATTERY_STATUS_NOT_CHARGING
            return if (idle && measured) SensorReading.Decimal(0.0) else null
        }
        val watts = microAmperes.toDouble() * millivolts / 1e9
        if (abs(watts) > MOST_WATTS) return null
        return SensorReading.Decimal(
            when (status) {
                BatteryManager.BATTERY_STATUS_DISCHARGING -> -abs(watts)
                BatteryManager.BATTERY_STATUS_CHARGING -> abs(watts)
                else -> watts
            },
        )
    }

    /**
     * 0 when nothing is charging or the battery is [full], so that the device does not keep the last number. While
     * charging, Android says -1 when it does not know the time, and some phones say 0: both are sent as -1, so that
     * the device does not keep an older number. Null when the battery does not tell what it does.
     */
    fun chargeTime(status: Int, millis: Long, full: Boolean = false): SensorReading? = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> when {
            full -> SensorReading.Whole(0)
            millis <= 0 -> SensorReading.Whole(-1)
            else -> SensorReading.Whole(maxOf(1, millis / 60_000 + if (millis % 60_000 >= 30_000) 1 else 0))
        }
        BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING,
        BatteryManager.BATTERY_STATUS_FULL -> SensorReading.Whole(0)
        else -> null
    }

    /**
     * [managed] says of each profile whether it is a work profile, null when the phone does not tell what it is.
     */
    fun workProfile(managed: List<Boolean?>): Boolean? = when {
        true in managed -> true
        null in managed -> null
        else -> false
    }

    fun cycles(cycles: Int): SensorReading? = if (cycles <= 0) null else SensorReading.Whole(cycles.toLong())

    /** In MB of 1000 kB. */
    fun megabytes(bytes: Long): SensorReading? = if (bytes < 0) null else SensorReading.Decimal(bytes / 1_000_000.0)

    fun memory(kilobytes: Long): SensorReading? = if (kilobytes <= 0) null else megabytes(kilobytes * 1024)

    fun standbyGroup(bucket: Int): SensorReading? = when (bucket) {
        BUCKET_EXEMPTED -> SensorText.UNRESTRICTED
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
