package nl.hnogames.domoticz.sensors.source

/** The size of the screen in its natural position, and the quarter turns away from that. */
class DisplayRaw(val width: Int, val height: Int, val quarterTurns: Int)

/** What the phone says about its screen, its lock and NFC, unmapped. Null when it cannot be read. */
interface ScreenSource {
    fun screenOn(): Boolean? = null
    fun deviceLocked(): Boolean? = null
    fun keyguardShowing(): Boolean? = null
    fun deviceSecure(): Boolean? = null
    fun keyguardSecure(): Boolean? = null

    /** As the phone's setting has it. The scale differs per phone, see [brightnessMax]. */
    fun brightness(): Int? = null

    /** The most [brightness] can be on this phone. */
    fun brightnessMax(): Int? = null

    /** The least the brightness slider gives. */
    fun brightnessMin(): Int? = null
    fun timeoutMillis(): Int? = null
    fun display(): DisplayRaw? = null
    fun accentColor(): Int? = null

    /** Null also without NFC. */
    fun nfcOn(): Boolean? = null
}
