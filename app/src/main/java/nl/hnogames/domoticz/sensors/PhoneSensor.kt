package nl.hnogames.domoticz.sensors

/**
 * The device types the sensors use. [mappedType] is what createdevice takes. [replyType] and [replySubType] are what
 * Domoticz is expected to call them in its device list; they only serve to find a device again after a lost reply and
 * are not yet proved against a server.
 */
enum class SensorDeviceType(
    val mappedType: Int,
    val replyType: String,
    val replySubType: String,
    val options: String? = null,
) {
    PERCENTAGE(0xF306, "General", "Percentage"),
    SWITCH(0xF449, "Light/Switch", "Switch"),
    TEXT(0xF313, "General", "Text"),
    TEMPERATURE(0x5005, "Temp", "LaCrosse TX3"),
    GIGABYTES(0xF31F, "General", "Custom Sensor", "1;GB"),
}

/**
 * The sensors. [id] is stored and [deviceLabel] is part of the device's name in Domoticz: neither may change.
 * A number is sent again when it moved at least [threshold]; a switch or a text on every change.
 */
enum class PhoneSensor(
    val id: String,
    val premium: Boolean,
    val type: SensorDeviceType,
    val deviceLabel: String,
    val threshold: Double? = null,
) {
    BATTERY_LEVEL("battery_level", false, SensorDeviceType.PERCENTAGE, "Battery level", 1.0),
    CHARGING("charging", false, SensorDeviceType.SWITCH, "Charging"),
    CONNECTION("connection", false, SensorDeviceType.TEXT, "Connection type"),
    CHARGER("charger", true, SensorDeviceType.TEXT, "Charger type"),
    BATTERY_TEMPERATURE("battery_temperature", true, SensorDeviceType.TEMPERATURE, "Battery temperature", 0.5),
    BATTERY_HEALTH("battery_health", true, SensorDeviceType.TEXT, "Battery health"),
    FREE_STORAGE("free_storage", true, SensorDeviceType.GIGABYTES, "Free storage", 0.1),
    RINGER("ringer", true, SensorDeviceType.TEXT, "Ringer mode"),
    DO_NOT_DISTURB("do_not_disturb", true, SensorDeviceType.SWITCH, "Do not disturb"),
    POWER_SAVING("power_saving", true, SensorDeviceType.SWITCH, "Power saving"),
    NEXT_ALARM("next_alarm", true, SensorDeviceType.TEXT, "Next alarm");

    /** The free sensors are on once the feature is; the others only when chosen. */
    val defaultOn: Boolean get() = !premium

    companion object {
        fun of(id: String): PhoneSensor? = values().firstOrNull { it.id == id }
    }
}
