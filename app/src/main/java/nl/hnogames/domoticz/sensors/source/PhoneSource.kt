package nl.hnogames.domoticz.sensors.source

/** A missing number of the battery broadcast. */
const val MISSING = Int.MIN_VALUE

/** The extras of the battery broadcast, as Android gives them. */
class BatteryRaw(
    val level: Int = MISSING,
    val scale: Int = MISSING,
    val status: Int = MISSING,
    val plugged: Int = MISSING,
    /** In tenths of a degree Celsius. */
    val temperature: Int = MISSING,
    val health: Int = MISSING,
    /** False for a phone without a battery: its other numbers then mean nothing. */
    val present: Boolean = true,
    /** In millivolts. */
    val voltage: Int = MISSING,
    val cycles: Int = MISSING,
)

/** The transports of the network in use. With a VPN these include those of the network below it, where known. */
class NetworkRaw(val wifi: Boolean = false, val mobile: Boolean = false, val ethernet: Boolean = false)

/** The next alarm in milliseconds; null when none is set. */
class AlarmRaw(val triggerAt: Long?)

/** What the phone says, unmapped. Null when it cannot be read. */
interface PhoneSource {
    fun battery(): BatteryRaw?

    /** Null also when there is no network. */
    fun network(): NetworkRaw?

    fun freeBytes(): Long?
    fun ringerMode(): Int?
    fun interruptionFilter(): Int?
    fun powerSaving(): Boolean?
    fun nextAlarm(): AlarmRaw?
}
