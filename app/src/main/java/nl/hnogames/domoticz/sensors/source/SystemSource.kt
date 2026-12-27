package nl.hnogames.domoticz.sensors.source

/** Bytes since the phone started; negative when the phone does not count them. */
enum class Traffic { APP_RECEIVED, APP_SENT, MOBILE_RECEIVED, MOBILE_SENT, TOTAL_RECEIVED, TOTAL_SENT }

/** What the phone says about itself and the app, unmapped. Null when it cannot be read. */
interface SystemSource {
    /** The current of the battery in microamperes, negative when it drains on most phones. */
    fun batteryCurrent(): Int? = null

    /** Milliseconds until the battery is full; negative when not known. */
    fun chargeTime(): Long? = null
    fun androidVersion(): String? = null
    fun securityPatch(): String? = null
    fun appVersion(): String? = null
    fun traffic(traffic: Traffic): Long? = null

    /** The memory of the app in kilobytes. */
    fun memory(): Long? = null
    fun dozing(): Boolean? = null

    /** Whether battery optimisation is off for this app. */
    fun unrestrictedBattery(): Boolean? = null
    fun appInactive(): Boolean? = null
    fun standbyBucket(): Int? = null

    /** When the phone started, in milliseconds. */
    fun startedAt(): Long? = null
    fun workProfile(): Boolean? = null

    /** Null also without a memory card. */
    fun cardFreeBytes(): Long? = null
}
