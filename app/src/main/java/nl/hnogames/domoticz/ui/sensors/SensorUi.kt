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
            PhoneSensor.DO_NOT_DISTURB_MODE -> SensorUi(R.string.sensors_name_do_not_disturb_mode, R.drawable.remove_24px)
            PhoneSensor.POWER_SAVING -> SensorUi(R.string.sensors_name_power_saving, R.drawable.wb_sunny_24px)
            PhoneSensor.UNRESTRICTED_BATTERY -> SensorUi(
                R.string.sensors_name_unrestricted_battery, R.drawable.battery_charging_90_24px,
                R.string.sensors_note_unrestricted_battery,
            )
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
            PhoneSensor.DOZE -> SensorUi(R.string.sensors_name_doze, R.drawable.info_24px, R.string.sensors_note_doze)
            PhoneSensor.SCREEN_ON -> SensorUi(R.string.sensors_name_screen_on, R.drawable.wb_sunny_24px, R.string.sensors_note_moment)
            PhoneSensor.PHONE_LOCKED -> SensorUi(R.string.sensors_name_phone_locked, R.drawable.info_24px, R.string.sensors_note_moment)
            PhoneSensor.LOCK_SCREEN_SHOWING -> SensorUi(R.string.sensors_name_lock_screen_showing, R.drawable.info_24px, R.string.sensors_note_moment)
            PhoneSensor.SCREEN_LOCK_SET -> SensorUi(R.string.sensors_name_screen_lock_set, R.drawable.info_24px)
            PhoneSensor.LOCK_SCREEN_SECURED -> SensorUi(R.string.sensors_name_lock_screen_secured, R.drawable.info_24px)
            PhoneSensor.SCREEN_BRIGHTNESS -> SensorUi(R.string.sensors_name_screen_brightness, R.drawable.wb_sunny_24px)
            PhoneSensor.SCREEN_TIMEOUT -> SensorUi(R.string.sensors_name_screen_timeout, R.drawable.wb_sunny_24px)
            PhoneSensor.SCREEN_ORIENTATION -> SensorUi(R.string.sensors_name_screen_orientation, R.drawable.info_24px, R.string.sensors_note_moment)
            PhoneSensor.SCREEN_ROTATION -> SensorUi(R.string.sensors_name_screen_rotation, R.drawable.info_24px, R.string.sensors_note_moment)
            PhoneSensor.ACCENT_COLOUR -> SensorUi(R.string.sensors_name_accent_colour, R.drawable.wb_sunny_24px)
            PhoneSensor.NFC -> SensorUi(R.string.sensors_name_nfc, R.drawable.nfc_24px)
            PhoneSensor.AUDIO_MODE -> SensorUi(R.string.sensors_name_audio_mode, R.drawable.notification_important_24px, R.string.sensors_note_moment)
            PhoneSensor.HEADPHONES -> SensorUi(R.string.sensors_name_headphones, R.drawable.notification_important_24px, R.string.sensors_note_moment)
            PhoneSensor.MICROPHONE_MUTED -> SensorUi(R.string.sensors_name_microphone_muted, R.drawable.mic_24px, R.string.sensors_note_moment)
            PhoneSensor.MUSIC_PLAYING -> SensorUi(R.string.sensors_name_music_playing, R.drawable.notification_important_24px, R.string.sensors_note_moment)
            PhoneSensor.SPEAKERPHONE -> SensorUi(R.string.sensors_name_speakerphone, R.drawable.notification_important_24px, R.string.sensors_note_moment)
            PhoneSensor.ALARM_VOLUME -> SensorUi(R.string.sensors_name_alarm_volume, R.drawable.notification_important_24px)
            PhoneSensor.CALL_VOLUME -> SensorUi(R.string.sensors_name_call_volume, R.drawable.notification_important_24px)
            PhoneSensor.MUSIC_VOLUME -> SensorUi(R.string.sensors_name_music_volume, R.drawable.notification_important_24px)
            PhoneSensor.RING_VOLUME -> SensorUi(R.string.sensors_name_ring_volume, R.drawable.notification_important_24px)
            PhoneSensor.NOTIFICATION_VOLUME -> SensorUi(R.string.sensors_name_notification_volume, R.drawable.notification_important_24px)
            PhoneSensor.SYSTEM_VOLUME -> SensorUi(R.string.sensors_name_system_volume, R.drawable.notification_important_24px)
            PhoneSensor.ACCESSIBILITY_VOLUME -> SensorUi(R.string.sensors_name_accessibility_volume, R.drawable.notification_important_24px)
            PhoneSensor.DIAL_TONE_VOLUME -> SensorUi(R.string.sensors_name_dial_tone_volume, R.drawable.notification_important_24px)
            PhoneSensor.ASSISTANT_VOLUME -> SensorUi(R.string.sensors_name_assistant_volume, R.drawable.notification_important_24px)
            PhoneSensor.BLUETOOTH -> SensorUi(R.string.sensors_name_bluetooth, R.drawable.bluetooth_24px)
            PhoneSensor.WIFI_ON -> SensorUi(R.string.sensors_name_wifi, R.drawable.network_wifi_24px)
            PhoneSensor.WIFI_SPEED -> SensorUi(R.string.sensors_name_wifi_speed, R.drawable.network_wifi_24px, R.string.sensors_note_moment)
            PhoneSensor.WIFI_FREQUENCY -> SensorUi(R.string.sensors_name_wifi_frequency, R.drawable.network_wifi_24px)
            PhoneSensor.WIFI_SIGNAL -> SensorUi(R.string.sensors_name_wifi_signal, R.drawable.network_wifi_24px, R.string.sensors_note_moment)
            PhoneSensor.IP_ADDRESS -> SensorUi(R.string.sensors_name_ip_address, R.drawable.language_24px)
            PhoneSensor.IPV6_ADDRESS -> SensorUi(R.string.sensors_name_ipv6_address, R.drawable.language_24px)
            PhoneSensor.MOBILE_OPERATOR -> SensorUi(R.string.sensors_name_mobile_operator, R.drawable.wifi_tethering_24px)
            PhoneSensor.MOBILE_DATA -> SensorUi(R.string.sensors_name_mobile_data, R.drawable.wifi_tethering_24px)
            PhoneSensor.DATA_ROAMING -> SensorUi(R.string.sensors_name_data_roaming, R.drawable.wifi_tethering_24px)
            PhoneSensor.MOBILE_SIGNAL -> SensorUi(R.string.sensors_name_mobile_signal, R.drawable.wifi_tethering_24px, R.string.sensors_note_moment)
            PhoneSensor.LIGHT -> SensorUi(R.string.sensors_name_light, R.drawable.wb_sunny_24px, R.string.sensors_note_app_open)
            PhoneSensor.AIR_PRESSURE -> SensorUi(R.string.sensors_name_air_pressure, R.drawable.opacity_24px, R.string.sensors_note_app_open)
            PhoneSensor.PROXIMITY -> SensorUi(R.string.sensors_name_proximity, R.drawable.info_24px, R.string.sensors_note_app_open)
            PhoneSensor.ANDROID_AUTO -> SensorUi(R.string.sensors_name_android_auto, R.drawable.shortcut_dashboard_24px)
            PhoneSensor.CAR_FUEL_LEVEL -> SensorUi(
                R.string.sensors_name_car_fuel_level, R.drawable.dashboard_24px, R.string.sensors_note_car,
            )
            PhoneSensor.CAR_BATTERY_LEVEL -> SensorUi(
                R.string.sensors_name_car_battery_level, R.drawable.battery_charging_90_24px, R.string.sensors_note_car,
            )
            PhoneSensor.CAR_RANGE ->
                SensorUi(R.string.sensors_name_car_range, R.drawable.dashboard_24px, R.string.sensors_note_car)
            PhoneSensor.CAR_LOW_ENERGY -> SensorUi(
                R.string.sensors_name_car_low_energy, R.drawable.battery_charging_90_24px, R.string.sensors_note_car,
            )
            PhoneSensor.CAR_ODOMETER ->
                SensorUi(R.string.sensors_name_car_odometer, R.drawable.dashboard_24px, R.string.sensors_note_car)
            PhoneSensor.FOLD_STATE -> SensorUi(R.string.sensors_name_fold_state, R.drawable.view_carousel_24px, R.string.sensors_note_app_open)
            PhoneSensor.COORDINATES -> SensorUi(R.string.sensors_name_coordinates, R.drawable.my_location_24px, R.string.sensors_note_location)
            PhoneSensor.ADDRESS -> SensorUi(R.string.sensors_name_address, R.drawable.my_location_24px, R.string.sensors_note_location)
            PhoneSensor.DISTANCE_HOME -> SensorUi(R.string.sensors_name_distance_home, R.drawable.my_location_24px, R.string.sensors_note_location)
            PhoneSensor.AT_HOME -> SensorUi(R.string.sensors_name_at_home, R.drawable.my_location_24px, R.string.sensors_note_location)
            PhoneSensor.CURRENT_PLACE -> SensorUi(R.string.sensors_name_current_place, R.drawable.my_location_24px, R.string.sensors_note_location)
            PhoneSensor.BLUETOOTH_DEVICES -> SensorUi(
                R.string.sensors_name_bluetooth_devices, R.drawable.bluetooth_24px, R.string.sensors_note_bluetooth_devices,
            )
            PhoneSensor.BEACON_SCANNING -> SensorUi(R.string.sensors_name_beacon_scanning, R.drawable.bluetooth_24px)
            PhoneSensor.NETWORK_TYPE -> SensorUi(
                R.string.sensors_name_network_type, R.drawable.wifi_tethering_24px, R.string.sensors_note_network_type,
            )
            PhoneSensor.SIM_2_OPERATOR -> SensorUi(R.string.sensors_name_sim_2_operator, R.drawable.wifi_tethering_24px)
            PhoneSensor.CALL_STATE -> SensorUi(
                R.string.sensors_name_call_state, R.drawable.wifi_tethering_24px, R.string.sensors_note_call_state,
            )
            PhoneSensor.STEPS ->
                SensorUi(R.string.sensors_name_steps, R.drawable.watch_24px, R.string.sensors_note_steps)
            PhoneSensor.STEPS_TODAY -> SensorUi(
                R.string.sensors_name_steps_today, R.drawable.watch_24px, R.string.sensors_note_steps_today,
            )
            PhoneSensor.DISTANCE_TODAY -> SensorUi(
                R.string.sensors_name_distance_today, R.drawable.watch_24px, R.string.sensors_note_steps_today,
            )
            PhoneSensor.FLOORS_TODAY -> SensorUi(
                R.string.sensors_name_floors_today, R.drawable.watch_24px, R.string.sensors_note_steps_today,
            )
            PhoneSensor.ELEVATION_TODAY -> SensorUi(
                R.string.sensors_name_elevation_today, R.drawable.watch_24px, R.string.sensors_note_steps_today,
            )
            PhoneSensor.TOTAL_CALORIES_TODAY -> SensorUi(
                R.string.sensors_name_total_calories_today, R.drawable.watch_24px, R.string.sensors_note_steps_today,
            )
            PhoneSensor.ACTIVE_CALORIES_TODAY -> SensorUi(
                R.string.sensors_name_active_calories_today, R.drawable.watch_24px, R.string.sensors_note_steps_today,
            )
            PhoneSensor.HYDRATION_TODAY -> SensorUi(
                R.string.sensors_name_hydration_today, R.drawable.opacity_24px, R.string.sensors_note_steps_today,
            )
            PhoneSensor.ACTIVITY ->
                SensorUi(R.string.sensors_name_activity, R.drawable.watch_24px, R.string.sensors_note_activity)
            PhoneSensor.LAST_SLEEP_DURATION -> SensorUi(
                R.string.sensors_name_last_sleep_duration, R.drawable.wb_sunny_24px, R.string.sensors_note_last_sleep,
            )
            PhoneSensor.LAST_DEEP_SLEEP -> SensorUi(
                R.string.sensors_name_last_deep_sleep, R.drawable.wb_sunny_24px, R.string.sensors_note_last_sleep_stage,
            )
            PhoneSensor.LAST_LIGHT_SLEEP -> SensorUi(
                R.string.sensors_name_last_light_sleep, R.drawable.wb_sunny_24px, R.string.sensors_note_last_sleep_stage,
            )
            PhoneSensor.LAST_REM_SLEEP -> SensorUi(
                R.string.sensors_name_last_rem_sleep, R.drawable.wb_sunny_24px, R.string.sensors_note_last_sleep_stage,
            )
            PhoneSensor.LAST_AWAKE_TIME -> SensorUi(
                R.string.sensors_name_last_awake_time, R.drawable.wb_sunny_24px, R.string.sensors_note_last_sleep_stage,
            )
            PhoneSensor.LAST_FELL_ASLEEP -> SensorUi(
                R.string.sensors_name_last_fell_asleep, R.drawable.wb_sunny_24px, R.string.sensors_note_last_sleep,
            )
            PhoneSensor.LAST_WOKE_UP -> SensorUi(
                R.string.sensors_name_last_woke_up, R.drawable.wb_sunny_24px, R.string.sensors_note_last_sleep,
            )
            PhoneSensor.LAST_WEIGHT -> SensorUi(
                R.string.sensors_name_last_weight, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_LEAN_MASS -> SensorUi(
                R.string.sensors_name_last_lean_body_mass, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_BONE_MASS -> SensorUi(
                R.string.sensors_name_last_bone_mass, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_BODY_WATER -> SensorUi(
                R.string.sensors_name_last_body_water, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_HEIGHT -> SensorUi(
                R.string.sensors_name_last_height, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_BASAL_METABOLIC_RATE -> SensorUi(
                R.string.sensors_name_last_basal_metabolic_rate, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_VO2_MAX -> SensorUi(
                R.string.sensors_name_last_vo2_max, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_BODY_FAT -> SensorUi(
                R.string.sensors_name_last_body_fat, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_HEART_RATE -> SensorUi(
                R.string.sensors_name_last_heart_rate, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_RESTING_HEART_RATE -> SensorUi(
                R.string.sensors_name_last_resting_heart_rate, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_HEART_RATE_VARIABILITY -> SensorUi(
                R.string.sensors_name_last_heart_rate_variability, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_BREATHING_RATE -> SensorUi(
                R.string.sensors_name_last_breathing_rate, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_OXYGEN_SATURATION -> SensorUi(
                R.string.sensors_name_last_oxygen_saturation, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_BODY_TEMPERATURE -> SensorUi(
                R.string.sensors_name_last_body_temperature, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_SYSTOLIC_PRESSURE -> SensorUi(
                R.string.sensors_name_last_systolic_pressure, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_DIASTOLIC_PRESSURE -> SensorUi(
                R.string.sensors_name_last_diastolic_pressure, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.LAST_BLOOD_GLUCOSE -> SensorUi(
                R.string.sensors_name_last_blood_glucose, R.drawable.watch_24px, R.string.sensors_note_last_reading,
            )
            PhoneSensor.SLEEP_CONFIDENCE -> SensorUi(
                R.string.sensors_name_sleep_confidence, R.drawable.wb_sunny_24px, R.string.sensors_note_sleep_confidence,
            )
            PhoneSensor.SLEEP_DURATION -> SensorUi(
                R.string.sensors_name_sleep_duration, R.drawable.wb_sunny_24px, R.string.sensors_note_sleep_duration,
            )
            PhoneSensor.WATCH_BATTERY_LEVEL -> SensorUi(
                R.string.sensors_name_watch_battery_level, R.drawable.watch_24px, R.string.sensors_note_watch,
            )
            PhoneSensor.WATCH_CHARGING ->
                SensorUi(R.string.sensors_name_watch_charging, R.drawable.watch_24px, R.string.sensors_note_watch)
            PhoneSensor.WATCH_ON_WRIST ->
                SensorUi(R.string.sensors_name_watch_on_wrist, R.drawable.watch_24px, R.string.sensors_note_watch)
            PhoneSensor.WATCH_CONNECTED ->
                SensorUi(R.string.sensors_name_watch_connected, R.drawable.watch_24px)
        }
    }
}
