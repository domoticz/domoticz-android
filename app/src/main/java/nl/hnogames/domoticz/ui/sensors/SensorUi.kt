package nl.hnogames.domoticz.ui.sensors

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.PhoneSensor

/** How the page shows a sensor. [note] says what its value does not tell. */
class SensorUi(
    @StringRes val name: Int,
    @DrawableRes val icon: Int,
    @StringRes val note: Int? = null,
) {
    companion object {
        fun of(sensor: PhoneSensor): SensorUi = when (sensor) {
            PhoneSensor.BATTERY_LEVEL -> SensorUi(R.string.sensors_name_battery_level, R.drawable.battery_charging_90_24px)
            PhoneSensor.CHARGING -> SensorUi(R.string.sensors_name_charging, R.drawable.battery_charging_90_24px)
            PhoneSensor.CONNECTION -> SensorUi(R.string.sensors_name_connection, R.drawable.network_wifi_24px)
            PhoneSensor.CHARGER -> SensorUi(R.string.sensors_name_charger, R.drawable.solar_power_24px)
            PhoneSensor.BATTERY_TEMPERATURE -> SensorUi(R.string.sensors_name_battery_temperature, R.drawable.mode_heat_24px)
            PhoneSensor.BATTERY_HEALTH -> SensorUi(R.string.sensors_name_battery_health, R.drawable.info_24px)
            PhoneSensor.FREE_STORAGE -> SensorUi(R.string.sensors_name_free_storage, R.drawable.dashboard_24px)
            PhoneSensor.RINGER -> SensorUi(R.string.sensors_name_ringer, R.drawable.notification_important_24px)
            PhoneSensor.DO_NOT_DISTURB -> SensorUi(R.string.sensors_name_do_not_disturb, R.drawable.remove_24px)
            PhoneSensor.POWER_SAVING -> SensorUi(R.string.sensors_name_power_saving, R.drawable.wb_sunny_24px)
            PhoneSensor.NEXT_ALARM -> SensorUi(R.string.sensors_name_next_alarm, R.drawable.date_range_24px)
            PhoneSensor.BATTERY_STATE -> SensorUi(R.string.sensors_name_battery_state, R.drawable.battery_charging_90_24px)
            PhoneSensor.BATTERY_POWER -> SensorUi(R.string.sensors_name_battery_power, R.drawable.battery_charging_90_24px, R.string.sensors_note_moment)
            PhoneSensor.CHARGE_TIME_LEFT -> SensorUi(R.string.sensors_name_charge_time_left, R.drawable.date_range_24px)
            PhoneSensor.BATTERY_CYCLES -> SensorUi(R.string.sensors_name_battery_cycles, R.drawable.battery_charging_90_24px)
            PhoneSensor.ANDROID_VERSION -> SensorUi(R.string.sensors_name_android_version, R.drawable.info_24px)
            PhoneSensor.SECURITY_PATCH -> SensorUi(R.string.sensors_name_security_patch, R.drawable.info_24px)
            PhoneSensor.APP_VERSION -> SensorUi(R.string.sensors_name_app_version, R.drawable.info_24px)
            PhoneSensor.APP_DATA_RECEIVED -> SensorUi(R.string.sensors_name_app_data_received, R.drawable.sync_24px, R.string.sensors_note_since_restart)
            PhoneSensor.APP_DATA_SENT -> SensorUi(R.string.sensors_name_app_data_sent, R.drawable.sync_24px, R.string.sensors_note_since_restart)
            PhoneSensor.APP_MEMORY -> SensorUi(R.string.sensors_name_app_memory, R.drawable.dashboard_24px)
            PhoneSensor.APP_INACTIVE -> SensorUi(R.string.sensors_name_app_inactive, R.drawable.info_24px, R.string.sensors_note_moment)
            PhoneSensor.APP_STANDBY_GROUP -> SensorUi(R.string.sensors_name_app_standby_group, R.drawable.info_24px)
            PhoneSensor.LAST_RESTART -> SensorUi(R.string.sensors_name_last_restart, R.drawable.date_range_24px)
            PhoneSensor.TIME_ZONE -> SensorUi(R.string.sensors_name_time_zone, R.drawable.date_range_24px)
            PhoneSensor.WORK_PROFILE -> SensorUi(R.string.sensors_name_work_profile, R.drawable.info_24px)
            PhoneSensor.FREE_MEMORY_CARD_STORAGE -> SensorUi(R.string.sensors_name_free_memory_card_storage, R.drawable.dashboard_24px)
            PhoneSensor.MOBILE_DATA_RECEIVED -> SensorUi(R.string.sensors_name_mobile_data_received, R.drawable.sync_24px, R.string.sensors_note_since_restart)
            PhoneSensor.MOBILE_DATA_SENT -> SensorUi(R.string.sensors_name_mobile_data_sent, R.drawable.sync_24px, R.string.sensors_note_since_restart)
            PhoneSensor.TOTAL_DATA_RECEIVED -> SensorUi(R.string.sensors_name_total_data_received, R.drawable.sync_24px, R.string.sensors_note_since_restart)
            PhoneSensor.TOTAL_DATA_SENT -> SensorUi(R.string.sensors_name_total_data_sent, R.drawable.sync_24px, R.string.sensors_note_since_restart)
        }
    }
}
