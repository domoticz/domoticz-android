package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.permissions.Feature

/** What a device shows, which also says how a reading is written. */
enum class DeviceShape { PERCENT, SWITCH, TEXT, TEMPERATURE, CUSTOM, LUX, BAROMETER }

/**
 * The device types the sensors use. [mappedType] is what createdevice takes. [replyType] and [replySubType] are what
 * Domoticz calls them in its device list; they only serve to find a device again after a lost reply.
 */
class SensorDeviceType private constructor(
    val shape: DeviceShape,
    val mappedType: Int,
    val replyType: String,
    val replySubType: String,
    val options: String? = null,
) {
    /** The unit of a custom sensor. */
    val unit: String? get() = options?.substringAfter(';')

    companion object {
        val PERCENTAGE = SensorDeviceType(DeviceShape.PERCENT, 0xF306, "General", "Percentage")
        val SWITCH = SensorDeviceType(DeviceShape.SWITCH, 0xF449, "Light/Switch", "Switch")
        val TEXT = SensorDeviceType(DeviceShape.TEXT, 0xF313, "General", "Text")
        val TEMPERATURE = SensorDeviceType(DeviceShape.TEMPERATURE, 0x5005, "Temp", "LaCrosse TX3")
        val LUX = SensorDeviceType(DeviceShape.LUX, 0xF601, "Lux", "Lux")
        val BAROMETER = SensorDeviceType(DeviceShape.BAROMETER, 0xF31A, "General", "Barometer")

        /**
         * A number with its own unit. Domoticz splits the option at ";", and may decode or strip the other characters
         * which are refused here.
         */
        fun custom(unit: String): SensorDeviceType {
            require(unit.isNotEmpty() && unit.none { it in ";%+<>&" || it.isISOControl() })
            return SensorDeviceType(DeviceShape.CUSTOM, 0xF31F, "General", "Custom Sensor", "1;$unit")
        }
    }
}

/** Where the page lists a sensor, in this order. */
enum class SensorCategory { BATTERY, SYSTEM, SCREEN, SOUND, NETWORK, SURROUNDINGS, CAR, WATCH, MOVEMENT, HEALTH, HEALTH_SLEEP, HEALTH_BODY, HEALTH_MEDICAL, LOCATION }

/**
 * The sensors. [id] is stored and may not change. [deviceLabel] is part of the device's name in Domoticz: a changed
 * one needs the earlier one in [formerLabels], by which devices with that name are still found.
 * A number is sent again when it moved at least [threshold], or, when that is more, [relative] times what was sent; a
 * switch or a text on every change. [minApi] is the first Android version which can tell the value.
 */
enum class PhoneSensor(
    val id: String,
    val premium: Boolean,
    val type: SensorDeviceType,
    val deviceLabel: String,
    val threshold: Double? = null,
    val group: SensorCategory,
    val relative: Double = 0.0,
    val minApi: Int = 26,
    /** The Domoticz icon of a switch, which else looks like a lamp: a line of its www/switch_icons.txt. */
    val icon: Int? = null,
    val formerLabels: List<String> = emptyList(),
    /** Tells where the phone is: needs the warning, the location rights and a safe address. */
    val location: Boolean = false,
    /** The permission feature without which there is nothing to send. */
    val feature: Feature? = null,
) {
    BATTERY_LEVEL("battery_level", false, SensorDeviceType.PERCENTAGE, "Battery level", 1.0, SensorCategory.BATTERY),
    CHARGING("charging", false, SensorDeviceType.SWITCH, "Charging", null, SensorCategory.BATTERY, icon = 30),
    CONNECTION("connection", false, SensorDeviceType.TEXT, "Connection type", null, SensorCategory.NETWORK),
    CHARGER("charger", true, SensorDeviceType.TEXT, "Charger type", null, SensorCategory.BATTERY),
    BATTERY_TEMPERATURE("battery_temperature", true, SensorDeviceType.TEMPERATURE, "Battery temperature", 0.5, SensorCategory.BATTERY),
    BATTERY_HEALTH("battery_health", true, SensorDeviceType.TEXT, "Battery health", null, SensorCategory.BATTERY),
    FREE_STORAGE("free_storage", true, SensorDeviceType.custom("GB"), "Free storage", 0.25, SensorCategory.SYSTEM),
    RINGER("ringer", true, SensorDeviceType.TEXT, "Ringer mode", null, SensorCategory.SOUND),
    DO_NOT_DISTURB("do_not_disturb", true, SensorDeviceType.SWITCH, "Do not disturb", null, SensorCategory.SOUND, icon = 13),
    DO_NOT_DISTURB_MODE("do_not_disturb_mode", true, SensorDeviceType.TEXT, "Do not disturb mode", null, SensorCategory.SOUND),
    POWER_SAVING("power_saving", true, SensorDeviceType.SWITCH, "Power saving", null, SensorCategory.BATTERY, icon = 9),
    // battery optimisation is off for this app
    UNRESTRICTED_BATTERY("unrestricted_battery", true, SensorDeviceType.SWITCH, "Unrestricted battery use", null,
        SensorCategory.BATTERY, icon = 9),
    NEXT_ALARM("next_alarm", true, SensorDeviceType.TEXT, "Next alarm", null, SensorCategory.SYSTEM),
    BATTERY_STATE("battery_state", true, SensorDeviceType.TEXT, "Battery state", null, SensorCategory.BATTERY),
    BATTERY_POWER("battery_power", true, SensorDeviceType.custom("W"), "Battery power", 1.0, SensorCategory.BATTERY),
    CHARGE_TIME_LEFT("charge_time_left", true, SensorDeviceType.custom("min"), "Charge time left", 5.0, SensorCategory.BATTERY, minApi = 28),
    BATTERY_CYCLES("battery_cycles", true, SensorDeviceType.custom("cycles"), "Battery cycles", 1.0, SensorCategory.BATTERY, minApi = 34),
    ANDROID_VERSION("android_version", true, SensorDeviceType.TEXT, "Android version", null, SensorCategory.SYSTEM),
    SECURITY_PATCH("security_patch", true, SensorDeviceType.TEXT, "Security patch", null, SensorCategory.SYSTEM),
    APP_VERSION("app_version", true, SensorDeviceType.TEXT, "App version", null, SensorCategory.SYSTEM),
    APP_DATA_RECEIVED("app_data_received", true, SensorDeviceType.custom("MB"), "App data received", 2.0, SensorCategory.SYSTEM),
    APP_DATA_SENT("app_data_sent", true, SensorDeviceType.custom("MB"), "App data sent", 2.0, SensorCategory.SYSTEM),
    APP_MEMORY("app_memory", true, SensorDeviceType.custom("MB"), "App memory", 20.0, SensorCategory.SYSTEM),
    APP_INACTIVE("app_inactive", true, SensorDeviceType.SWITCH, "App inactive", null, SensorCategory.SYSTEM, icon = 18),
    APP_STANDBY_GROUP("app_standby_group", true, SensorDeviceType.TEXT, "App standby group", null, SensorCategory.SYSTEM, minApi = 28),
    LAST_RESTART("last_restart", true, SensorDeviceType.TEXT, "Last restart", null, SensorCategory.SYSTEM),
    TIME_ZONE("time_zone", true, SensorDeviceType.TEXT, "Time zone", null, SensorCategory.SYSTEM),
    WORK_PROFILE("work_profile", true, SensorDeviceType.SWITCH, "Work profile", null, SensorCategory.SYSTEM, icon = 18),
    FREE_MEMORY_CARD_STORAGE("free_memory_card_storage", true, SensorDeviceType.custom("GB"), "Free SD card storage", 0.1, SensorCategory.SYSTEM,
        formerLabels = listOf("Free memory card storage")),
    MOBILE_DATA_RECEIVED("mobile_data_received", true, SensorDeviceType.custom("MB"), "Mobile data received", 25.0, SensorCategory.NETWORK),
    MOBILE_DATA_SENT("mobile_data_sent", true, SensorDeviceType.custom("MB"), "Mobile data sent", 25.0, SensorCategory.NETWORK),
    TOTAL_DATA_RECEIVED("total_data_received", true, SensorDeviceType.custom("MB"), "Total data received", 25.0, SensorCategory.NETWORK),
    TOTAL_DATA_SENT("total_data_sent", true, SensorDeviceType.custom("MB"), "Total data sent", 25.0, SensorCategory.NETWORK),
    DOZE("doze", true, SensorDeviceType.SWITCH, "Doze", null, SensorCategory.SYSTEM, icon = 18),
    SCREEN_ON("screen_on", true, SensorDeviceType.SWITCH, "Screen on", null, SensorCategory.SCREEN, icon = 18),
    PHONE_LOCKED("phone_locked", true, SensorDeviceType.SWITCH, "Phone locked", null, SensorCategory.SCREEN, icon = 18),
    LOCK_SCREEN_SHOWING("lock_screen_showing", true, SensorDeviceType.SWITCH, "Lock screen showing", null, SensorCategory.SCREEN, icon = 18),
    SCREEN_LOCK_SET("screen_lock_set", true, SensorDeviceType.SWITCH, "Screen lock set", null, SensorCategory.SCREEN, icon = 18),
    LOCK_SCREEN_SECURED("lock_screen_secured", true, SensorDeviceType.SWITCH, "PIN or SIM lock set", null, SensorCategory.SCREEN, icon = 18,
        formerLabels = listOf("Lock screen secured")),
    SCREEN_BRIGHTNESS("screen_brightness", true, SensorDeviceType.PERCENTAGE, "Screen brightness", 5.0, SensorCategory.SCREEN),
    SCREEN_TIMEOUT("screen_timeout", true, SensorDeviceType.custom("s"), "Screen timeout", 1.0, SensorCategory.SCREEN),
    SCREEN_ORIENTATION("screen_orientation", true, SensorDeviceType.TEXT, "Screen orientation", null, SensorCategory.SCREEN),
    SCREEN_ROTATION("screen_rotation", true, SensorDeviceType.custom("°"), "Screen rotation", 1.0, SensorCategory.SCREEN),
    ACCENT_COLOUR("accent_colour", true, SensorDeviceType.TEXT, "Accent colour", null, SensorCategory.SCREEN, minApi = 31),
    NFC("nfc", true, SensorDeviceType.SWITCH, "NFC", null, SensorCategory.NETWORK, icon = 9),
    AUDIO_MODE("audio_mode", true, SensorDeviceType.TEXT, "Audio mode", null, SensorCategory.SOUND),
    HEADPHONES("headphones", true, SensorDeviceType.SWITCH, "Audio output connected", null, SensorCategory.SOUND, icon = 8,
        formerLabels = listOf("Headphones")),
    MICROPHONE_MUTED("microphone_muted", true, SensorDeviceType.SWITCH, "Microphone muted", null, SensorCategory.SOUND, icon = 9),
    MUSIC_PLAYING("music_playing", true, SensorDeviceType.SWITCH, "Media playing", null, SensorCategory.SOUND, icon = 12,
        formerLabels = listOf("Music playing")),
    SPEAKERPHONE("speakerphone", true, SensorDeviceType.SWITCH, "Speakerphone", null, SensorCategory.SOUND, icon = 8),
    ALARM_VOLUME("alarm_volume", true, SensorDeviceType.PERCENTAGE, "Alarm volume", 1.0, SensorCategory.SOUND),
    CALL_VOLUME("call_volume", true, SensorDeviceType.PERCENTAGE, "Call volume", 1.0, SensorCategory.SOUND),
    MUSIC_VOLUME("music_volume", true, SensorDeviceType.PERCENTAGE, "Music volume", 1.0, SensorCategory.SOUND),
    RING_VOLUME("ring_volume", true, SensorDeviceType.PERCENTAGE, "Ring volume", 1.0, SensorCategory.SOUND),
    NOTIFICATION_VOLUME("notification_volume", true, SensorDeviceType.PERCENTAGE, "Notification volume", 1.0, SensorCategory.SOUND),
    SYSTEM_VOLUME("system_volume", true, SensorDeviceType.PERCENTAGE, "System volume", 1.0, SensorCategory.SOUND),
    ACCESSIBILITY_VOLUME("accessibility_volume", true, SensorDeviceType.PERCENTAGE, "Accessibility volume", 1.0, SensorCategory.SOUND),
    DIAL_TONE_VOLUME("dial_tone_volume", true, SensorDeviceType.PERCENTAGE, "Dial tone volume", 1.0, SensorCategory.SOUND),
    ASSISTANT_VOLUME("assistant_volume", true, SensorDeviceType.PERCENTAGE, "Assistant volume", 1.0, SensorCategory.SOUND, minApi = 37),
    BLUETOOTH("bluetooth", true, SensorDeviceType.SWITCH, "Bluetooth", null, SensorCategory.NETWORK, icon = 9),
    WIFI_ON("wifi", true, SensorDeviceType.SWITCH, "Wi-Fi", null, SensorCategory.NETWORK, icon = 9),
    WIFI_SPEED("wifi_speed", true, SensorDeviceType.custom("Mbps"), "Wi-Fi speed", 50.0, SensorCategory.NETWORK),
    WIFI_FREQUENCY("wifi_frequency", true, SensorDeviceType.custom("MHz"), "Wi-Fi frequency", 1.0, SensorCategory.NETWORK),
    WIFI_SIGNAL("wifi_signal", true, SensorDeviceType.custom("dBm"), "Wi-Fi signal", 5.0, SensorCategory.NETWORK),
    IP_ADDRESS("ip_address", true, SensorDeviceType.TEXT, "IP address", null, SensorCategory.NETWORK),
    IPV6_ADDRESS("ipv6_address", true, SensorDeviceType.TEXT, "IPv6 address", null, SensorCategory.NETWORK),
    MOBILE_OPERATOR("mobile_operator", true, SensorDeviceType.TEXT, "Mobile operator", null, SensorCategory.NETWORK),
    MOBILE_DATA("mobile_data", true, SensorDeviceType.SWITCH, "Mobile data", null, SensorCategory.NETWORK, icon = 18),
    DATA_ROAMING("data_roaming", true, SensorDeviceType.SWITCH, "Data roaming", null, SensorCategory.NETWORK, minApi = 29, icon = 18),
    MOBILE_SIGNAL("mobile_signal", true, SensorDeviceType.custom("dBm"), "Mobile signal", 5.0, SensorCategory.NETWORK, minApi = 29),
    LIGHT("light", true, SensorDeviceType.LUX, "Light level", 5.0, SensorCategory.SURROUNDINGS, relative = 0.1,
        formerLabels = listOf("Light")),
    AIR_PRESSURE("air_pressure", true, SensorDeviceType.BAROMETER, "Air pressure", 0.5, SensorCategory.SURROUNDINGS),
    PROXIMITY("proximity", true, SensorDeviceType.custom("cm"), "Proximity", 1.0, SensorCategory.SURROUNDINGS),
    ANDROID_AUTO("android_auto", true, SensorDeviceType.SWITCH, "Android Auto", null, SensorCategory.CAR, icon = 9),
    // what the car told while our car screen was there, see CarCollector
    CAR_FUEL_LEVEL("car_fuel_level", true, SensorDeviceType.PERCENTAGE, "Car fuel level", 1.0, SensorCategory.CAR,
        feature = Feature.SENSOR_CAR_FUEL),
    CAR_BATTERY_LEVEL("car_battery_level", true, SensorDeviceType.PERCENTAGE, "Car battery level", 1.0,
        SensorCategory.CAR, feature = Feature.SENSOR_CAR_FUEL),
    CAR_RANGE("car_range", true, SensorDeviceType.custom("km"), "Car range", 5.0, SensorCategory.CAR,
        feature = Feature.SENSOR_CAR_FUEL),
    CAR_LOW_ENERGY("car_low_on_energy", true, SensorDeviceType.SWITCH, "Car low on energy", null, SensorCategory.CAR,
        icon = 9, feature = Feature.SENSOR_CAR_FUEL),
    CAR_ODOMETER("car_odometer", true, SensorDeviceType.custom("km"), "Car odometer", 1.0, SensorCategory.CAR,
        feature = Feature.SENSOR_CAR_MILEAGE),
    FOLD_STATE("fold_state", true, SensorDeviceType.TEXT, "Fold state", null, SensorCategory.SCREEN, minApi = 30),
    COORDINATES("coordinates", true, SensorDeviceType.TEXT, "Coordinates", null, SensorCategory.LOCATION,
        location = true, feature = Feature.SENSOR_LOCATION),
    DISTANCE_HOME("distance_to_home", true, SensorDeviceType.custom("km"), "Distance to home", 0.5, SensorCategory.LOCATION,
        relative = 0.05, location = true, feature = Feature.SENSOR_LOCATION),
    AT_HOME("at_home", true, SensorDeviceType.SWITCH, "At home", null, SensorCategory.LOCATION, icon = 18,
        location = true, feature = Feature.SENSOR_LOCATION),
    CURRENT_PLACE("current_place", true, SensorDeviceType.TEXT, "Current place", null, SensorCategory.LOCATION,
        location = true, feature = Feature.SENSOR_LOCATION),
    ADDRESS("address", true, SensorDeviceType.TEXT, "Address", null, SensorCategory.LOCATION,
        location = true, feature = Feature.SENSOR_LOCATION),
    BLUETOOTH_DEVICES("bluetooth_devices_connected", true, SensorDeviceType.custom("devices"),
        "Bluetooth devices connected", 1.0, SensorCategory.NETWORK, feature = Feature.SENSOR_BLUETOOTH),
    BEACON_SCANNING("beacon_scanning", true, SensorDeviceType.SWITCH, "Beacon scanning", null, SensorCategory.NETWORK,
        icon = 18),
    // from Android 10 only: below that the phone permission would also give the IMEI to the app
    NETWORK_TYPE("mobile_network_type", true, SensorDeviceType.TEXT, "Mobile network type", null, SensorCategory.NETWORK,
        minApi = 29, feature = Feature.SENSOR_NETWORK_TYPE),
    SIM_2_OPERATOR("sim_2_operator", true, SensorDeviceType.TEXT, "SIM 2 operator", null, SensorCategory.NETWORK,
        minApi = 29, feature = Feature.SENSOR_PHONE),
    CALL_STATE("call_state", true, SensorDeviceType.TEXT, "Call state", null, SensorCategory.SYSTEM, minApi = 29,
        feature = Feature.SENSOR_PHONE),
    // the physical activity permission began with Android 10
    STEPS("steps", true, SensorDeviceType.custom("steps"), "Steps", 50.0, SensorCategory.MOVEMENT, minApi = 29,
        feature = Feature.SENSOR_ACTIVITY),
    ACTIVITY("activity", true, SensorDeviceType.TEXT, "Activity", null, SensorCategory.MOVEMENT, minApi = 29,
        feature = Feature.SENSOR_ACTIVITY),
    SLEEP_CONFIDENCE("sleep_confidence", true, SensorDeviceType.PERCENTAGE, "Sleep confidence", 10.0,
        SensorCategory.MOVEMENT, minApi = 29, feature = Feature.SENSOR_ACTIVITY),
    SLEEP_DURATION("sleep_duration", true, SensorDeviceType.custom("min"), "Sleep duration", 1.0,
        SensorCategory.MOVEMENT, minApi = 29, feature = Feature.SENSOR_ACTIVITY),
    // read from Health Connect, which the phone says whether it has
    STEPS_TODAY("steps_today", true, SensorDeviceType.custom("steps"), "Steps today", 50.0, SensorCategory.HEALTH,
        minApi = 28),
    DISTANCE_TODAY("distance_today", true, SensorDeviceType.custom("km"), "Distance today", 0.1,
        SensorCategory.HEALTH, minApi = 28),
    FLOORS_TODAY("floors_today", true, SensorDeviceType.custom("floors"), "Floors today", 1.0, SensorCategory.HEALTH,
        minApi = 28),
    ELEVATION_TODAY("elevation_today", true, SensorDeviceType.custom("m"), "Elevation today", 5.0,
        SensorCategory.HEALTH, minApi = 28),
    TOTAL_CALORIES_TODAY("total_calories_today", true, SensorDeviceType.custom("kcal"), "Total calories today", 25.0,
        SensorCategory.HEALTH, minApi = 28),
    ACTIVE_CALORIES_TODAY("active_calories_today", true, SensorDeviceType.custom("kcal"), "Active calories today",
        10.0, SensorCategory.HEALTH, minApi = 28),
    HYDRATION_TODAY("hydration_today", true, SensorDeviceType.custom("L"), "Hydration today", 0.1,
        SensorCategory.HEALTH, minApi = 28),
    LAST_SLEEP_DURATION("last_sleep_duration", true, SensorDeviceType.custom("min"), "Last sleep duration", 1.0,
        SensorCategory.HEALTH_SLEEP, minApi = 28),
    LAST_DEEP_SLEEP("last_deep_sleep", true, SensorDeviceType.custom("min"), "Last deep sleep", 1.0,
        SensorCategory.HEALTH_SLEEP, minApi = 28),
    LAST_LIGHT_SLEEP("last_light_sleep", true, SensorDeviceType.custom("min"), "Last light sleep", 1.0,
        SensorCategory.HEALTH_SLEEP, minApi = 28),
    LAST_REM_SLEEP("last_rem_sleep", true, SensorDeviceType.custom("min"), "Last REM sleep", 1.0,
        SensorCategory.HEALTH_SLEEP, minApi = 28),
    LAST_AWAKE_TIME("last_awake_time", true, SensorDeviceType.custom("min"), "Last awake time", 1.0,
        SensorCategory.HEALTH_SLEEP, minApi = 28),
    LAST_FELL_ASLEEP("last_fell_asleep", true, SensorDeviceType.TEXT, "Last fell asleep", null,
        SensorCategory.HEALTH_SLEEP, minApi = 28),
    LAST_WOKE_UP("last_woke_up", true, SensorDeviceType.TEXT, "Last woke up", null,
        SensorCategory.HEALTH_SLEEP, minApi = 28),
    LAST_WEIGHT("last_weight", true, SensorDeviceType.custom("kg"), "Last weight", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_LEAN_MASS("last_lean_body_mass", true, SensorDeviceType.custom("kg"), "Last lean body mass", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_BONE_MASS("last_bone_mass", true, SensorDeviceType.custom("kg"), "Last bone mass", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_BODY_WATER("last_body_water", true, SensorDeviceType.custom("kg"), "Last body water", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_HEIGHT("last_height", true, SensorDeviceType.custom("cm"), "Last height", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_BASAL_METABOLIC_RATE("last_basal_metabolic_rate", true, SensorDeviceType.custom("kcal/day"), "Last basal metabolic rate", 1.0,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_VO2_MAX("last_vo2_max", true, SensorDeviceType.custom("ml/kg/min"), "Last VO2 max", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_BODY_FAT("last_body_fat", true, SensorDeviceType.PERCENTAGE, "Last body fat", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_HEART_RATE("last_heart_rate", true, SensorDeviceType.custom("bpm"), "Last heart rate", 1.0,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_RESTING_HEART_RATE("last_resting_heart_rate", true, SensorDeviceType.custom("bpm"), "Last resting heart rate", 1.0,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_HEART_RATE_VARIABILITY("last_heart_rate_variability", true, SensorDeviceType.custom("ms"), "Last heart rate variability", 1.0,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_BREATHING_RATE("last_breathing_rate", true, SensorDeviceType.custom("breaths/min"), "Last breathing rate", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_OXYGEN_SATURATION("last_oxygen_saturation", true, SensorDeviceType.PERCENTAGE, "Last oxygen saturation", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_BODY_TEMPERATURE("last_body_temperature", true, SensorDeviceType.TEMPERATURE, "Last body temperature", 0.1,
        SensorCategory.HEALTH_BODY, minApi = 28),
    LAST_SYSTOLIC_PRESSURE("last_systolic_pressure", true, SensorDeviceType.custom("mmHg"), "Last systolic pressure",
        1.0, SensorCategory.HEALTH_MEDICAL, minApi = 28),
    LAST_DIASTOLIC_PRESSURE("last_diastolic_pressure", true, SensorDeviceType.custom("mmHg"), "Last diastolic pressure",
        1.0, SensorCategory.HEALTH_MEDICAL, minApi = 28),
    LAST_BLOOD_GLUCOSE("last_blood_glucose", true, SensorDeviceType.custom("mmol/l"), "Last blood glucose", 0.1,
        SensorCategory.HEALTH_MEDICAL, minApi = 28),
    // the watch is asked when the phone sends, see WatchSource
    WATCH_BATTERY_LEVEL("watch_battery_level", true, SensorDeviceType.PERCENTAGE, "Watch battery level", 1.0,
        SensorCategory.WATCH),
    WATCH_CHARGING("watch_charging", true, SensorDeviceType.SWITCH, "Watch charging", null, SensorCategory.WATCH,
        icon = 30),
    WATCH_ON_WRIST("watch_on_wrist", true, SensorDeviceType.SWITCH, "Watch on wrist", null, SensorCategory.WATCH,
        icon = 18),
    WATCH_CONNECTED("watch_connected", true, SensorDeviceType.SWITCH, "Watch connected", null, SensorCategory.WATCH,
        icon = 9);

    /** Has nothing to say without the location which is set in Domoticz. */
    val needsHome: Boolean get() = this == DISTANCE_HOME || this == AT_HOME

    /** Play services tells its value by itself, the phone is not asked. */
    val fromEvent: Boolean get() = this == ACTIVITY || this == SLEEP_CONFIDENCE || this == SLEEP_DURATION

    /** The car tells its value while our car screen is there; an old one is not sent again as if it were new. */
    val car: Boolean get() = feature == Feature.SENSOR_CAR_FUEL || feature == Feature.SENSOR_CAR_MILEAGE

    val watch: Boolean get() = group == SensorCategory.WATCH

    /** Its value is only of the moment it was told, so an unchanged one is not sent again. */
    val neverRepeated: Boolean get() = car || watch || health?.lastReading == true

    /** Its value was told and kept, the phone is not asked for it. */
    val kept: Boolean get() = fromEvent || car

    /** The free sensors are on once the feature is; the others only when chosen. */
    val defaultOn: Boolean get() = !premium

    /**
     * The other number of the same measurement. One which is sent takes the other along when that holds an older
     * measurement, and "Only on Wi-Fi" of either holds both back. A refusal of the server or a wait after an error can
     * still leave one of them behind for a while.
     */
    val partner: PhoneSensor?
        get() = when (this) {
            LAST_SYSTOLIC_PRESSURE -> LAST_DIASTOLIC_PRESSURE
            LAST_DIASTOLIC_PRESSURE -> LAST_SYSTOLIC_PRESSURE
            else -> null
        }

    /** Not for what tells about the connection: held back away from Wi-Fi it would never say that Wi-Fi is gone. */
    val mayWaitForWifi: Boolean
        get() = when (this) {
            CONNECTION, WIFI_ON, WIFI_SPEED, WIFI_FREQUENCY, WIFI_SIGNAL, IP_ADDRESS, IPV6_ADDRESS, MOBILE_OPERATOR,
            MOBILE_DATA, DATA_ROAMING, MOBILE_SIGNAL,
            -> false
            else -> true
        }

    companion object {
        fun of(id: String): PhoneSensor? = values().firstOrNull { it.id == id }
    }
}
