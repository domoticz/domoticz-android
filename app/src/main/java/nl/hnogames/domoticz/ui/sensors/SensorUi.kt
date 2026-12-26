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
        }
    }
}
