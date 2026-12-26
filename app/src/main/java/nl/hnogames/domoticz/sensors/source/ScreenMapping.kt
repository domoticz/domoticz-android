package nl.hnogames.domoticz.sensors.source

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioManager
import nl.hnogames.domoticz.sensors.SensorReading
import nl.hnogames.domoticz.sensors.SensorText
import java.util.Locale

/** As [PhoneMapping], for the screen and the sound. */
object ScreenMapping {
    private const val BRIGHTEST = 255

    fun brightness(raw: Int): SensorReading? = if (raw !in 0..BRIGHTEST) {
        null
    } else {
        SensorReading.Percent((raw * 100 + BRIGHTEST / 2) / BRIGHTEST)
    }

    fun timeout(millis: Int): SensorReading? = if (millis <= 0) null else SensorReading.Whole(millis / 1000L)

    fun orientation(display: DisplayRaw): SensorReading? {
        if (display.width <= 0 || display.height <= 0 || display.quarterTurns !in 0..3) return null
        val wide = (display.width > display.height) != (display.quarterTurns % 2 == 1)
        return SensorReading.Text(if (wide) SensorText.LANDSCAPE else SensorText.PORTRAIT)
    }

    fun rotation(display: DisplayRaw): SensorReading? =
        if (display.quarterTurns !in 0..3) null else SensorReading.Whole(display.quarterTurns * 90L)

    fun color(color: Int): SensorReading? =
        SensorReading.Words.of(String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF))

    fun audioMode(mode: Int): SensorReading? = when (mode) {
        AudioManager.MODE_NORMAL -> SensorText.NORMAL
        AudioManager.MODE_RINGTONE -> SensorText.RINGING
        AudioManager.MODE_IN_CALL -> SensorText.IN_CALL
        AudioManager.MODE_IN_COMMUNICATION -> SensorText.IN_COMMUNICATION
        AudioManager.MODE_CALL_SCREENING -> SensorText.CALL_SCREENING
        else -> null
    }?.let { SensorReading.Text(it) }

    // only numbers are compared, so a type of a newer version does no harm
    @SuppressLint("InlinedApi")
    private val HEADPHONES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_HEARING_AID,
    )

    fun headphones(outputs: List<Int>): SensorReading = SensorReading.Flag(outputs.any { it in HEADPHONES })

    fun volume(volume: VolumeRaw): SensorReading? = if (volume.max <= 0 || volume.current !in 0..volume.max) {
        null
    } else {
        SensorReading.Percent(((volume.current * 100L + volume.max / 2) / volume.max).toInt())
    }
}
