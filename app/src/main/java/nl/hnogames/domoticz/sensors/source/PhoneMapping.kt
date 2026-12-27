package nl.hnogames.domoticz.sensors.source

import android.app.NotificationManager
import android.media.AudioManager
import android.os.BatteryManager
import android.telephony.TelephonyManager
import nl.hnogames.domoticz.sensors.SensorReading
import nl.hnogames.domoticz.sensors.SensorText
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Raw Android values to readings. Null for what cannot be told: then nothing is sent. */
object PhoneMapping {
    fun level(battery: BatteryRaw): SensorReading? {
        if (battery.level < 0 || battery.scale <= 0) return null
        val percent = (battery.level * 100L + battery.scale / 2) / battery.scale
        return SensorReading.Percent(percent.coerceAtMost(100).toInt())
    }

    fun charging(battery: BatteryRaw): SensorReading? = when (battery.status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> SensorReading.Flag(true)
        // full is also the state just after the charger is taken out
        BatteryManager.BATTERY_STATUS_FULL ->
            if (battery.plugged == MISSING) null else SensorReading.Flag(battery.plugged != 0)
        BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> SensorReading.Flag(false)
        else -> null
    }

    fun charger(battery: BatteryRaw): SensorReading? = when (battery.plugged) {
        0 -> SensorText.NONE
        BatteryManager.BATTERY_PLUGGED_AC -> SensorText.AC
        BatteryManager.BATTERY_PLUGGED_USB -> SensorText.USB
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> SensorText.WIRELESS
        BatteryManager.BATTERY_PLUGGED_DOCK -> SensorText.DOCK
        else -> null
    }?.let { SensorReading.Text(it) }

    /**
     * The generation of a TelephonyManager.NETWORK_TYPE_*. 5G on top of a 4G network is reported as 4G by Android.
     * Null for Wi-Fi calling, which is no mobile network.
     */
    fun networkType(type: Int): SensorReading? = when (type) {
        TelephonyManager.NETWORK_TYPE_UNKNOWN -> SensorText.NONE
        TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_1xRTT, TelephonyManager.NETWORK_TYPE_IDEN, TelephonyManager.NETWORK_TYPE_GSM,
        -> SensorText.MOBILE_2G
        TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A, TelephonyManager.NETWORK_TYPE_EVDO_B,
        TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_EHRPD,
        TelephonyManager.NETWORK_TYPE_TD_SCDMA,
        -> SensorText.MOBILE_3G
        TelephonyManager.NETWORK_TYPE_LTE -> SensorText.MOBILE_4G
        TelephonyManager.NETWORK_TYPE_NR -> SensorText.MOBILE_5G
        else -> null
    }?.let { SensorReading.Text(it) }

    fun callState(state: Int): SensorReading? = when (state) {
        TelephonyManager.CALL_STATE_IDLE -> SensorText.IDLE
        TelephonyManager.CALL_STATE_RINGING -> SensorText.RINGING
        TelephonyManager.CALL_STATE_OFFHOOK -> SensorText.IN_CALL
        else -> null
    }?.let { SensorReading.Text(it) }

    fun temperature(battery: BatteryRaw): SensorReading? =
        if (battery.temperature == MISSING) null else SensorReading.Decimal(battery.temperature / 10.0)

    fun health(battery: BatteryRaw): SensorReading? = if (battery.health == MISSING) {
        null
    } else {
        SensorReading.Text(
            when (battery.health) {
                BatteryManager.BATTERY_HEALTH_GOOD -> SensorText.GOOD
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> SensorText.OVERHEATED
                BatteryManager.BATTERY_HEALTH_DEAD -> SensorText.DEAD
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> SensorText.OVER_VOLTAGE
                BatteryManager.BATTERY_HEALTH_COLD -> SensorText.COLD
                BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> SensorText.FAILURE
                else -> SensorText.UNKNOWN
            },
        )
    }

    fun connection(network: NetworkRaw): SensorReading = SensorReading.Text(
        when {
            network.wifi -> SensorText.WIFI
            network.ethernet -> SensorText.ETHERNET
            network.mobile -> SensorText.MOBILE_DATA
            else -> SensorText.OTHER
        },
    )

    /** In GB of 1000 MB, as Android's storage settings count. */
    fun freeStorage(bytes: Long): SensorReading? =
        if (bytes < 0) null else SensorReading.Decimal(bytes / 1_000_000_000.0)

    fun ringer(mode: Int): SensorReading? = when (mode) {
        AudioManager.RINGER_MODE_NORMAL -> SensorText.NORMAL
        AudioManager.RINGER_MODE_VIBRATE -> SensorText.VIBRATE
        AudioManager.RINGER_MODE_SILENT -> SensorText.SILENT
        else -> null
    }?.let { SensorReading.Text(it) }

    fun doNotDisturb(filter: Int): SensorReading? = when (filter) {
        NotificationManager.INTERRUPTION_FILTER_ALL -> SensorReading.Flag(false)
        NotificationManager.INTERRUPTION_FILTER_PRIORITY,
        NotificationManager.INTERRUPTION_FILTER_NONE,
        NotificationManager.INTERRUPTION_FILTER_ALARMS,
        -> SensorReading.Flag(true)
        else -> null
    }

    /** Which of the modes, which [doNotDisturb] does not tell apart. */
    fun doNotDisturbMode(filter: Int): SensorReading? = when (filter) {
        NotificationManager.INTERRUPTION_FILTER_ALL -> SensorText.OFF
        NotificationManager.INTERRUPTION_FILTER_PRIORITY -> SensorText.PRIORITY_ONLY
        NotificationManager.INTERRUPTION_FILTER_ALARMS -> SensorText.ALARMS_ONLY
        NotificationManager.INTERRUPTION_FILTER_NONE -> SensorText.TOTAL_SILENCE
        else -> null
    }?.let { SensorReading.Text(it) }

    fun alarm(alarm: AlarmRaw, zone: ZoneId): SensorReading =
        SensorReading.Alarm(alarm.triggerAt?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone) })
}
