package nl.hnogames.domoticz.sensors.source

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioManager
import nl.hnogames.domoticz.sensors.SensorReading
import nl.hnogames.domoticz.sensors.SensorText
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** As [PhoneMapping], for the screen and the sound. */
object ScreenMapping {
    private const val HLG_R = 0.5
    private const val HLG_A = 0.17883277
    private const val HLG_B = 0.28466892
    private const val HLG_C = 0.55991073

    /**
     * Where Android's brightness slider stands. The stored number is linear in light and the slider is not: this is
     * the mapping of Android's BrightnessUtils (the HLG curve). [max] is the phone's own brightest, which some make
     * far more than 255; null when it cannot be read. [min] is its dimmest, the left end of the slider.
     */
    fun brightness(raw: Int, max: Int?, min: Int? = null): SensorReading? {
        if (max == null || max <= 0 || raw !in 0..max) return null
        val low = min?.takeIf { it in 0 until max } ?: 0
        val linear = (raw - low).coerceAtLeast(0).toDouble() / (max - low) * 12
        val gamma = if (linear <= 1) sqrt(linear) * HLG_R else HLG_A * ln(linear - HLG_B) + HLG_C
        return SensorReading.Percent((gamma * 100).roundToInt().coerceIn(0, 100))
    }

    /**
     * Outside a call the loudspeaker is where sound goes anyway on many phones, so only a call can have it on.
     * [onSpeaker] is only asked during a call.
     */
    fun speakerphone(mode: Int, onSpeaker: () -> Boolean?): SensorReading? =
        if (mode != AudioManager.MODE_IN_CALL && mode != AudioManager.MODE_IN_COMMUNICATION) {
            SensorReading.Flag(false)
        } else {
            onSpeaker()?.let { SensorReading.Flag(it) }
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
