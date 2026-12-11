package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.Level
import nl.hnogames.domoticz.ui.device.card.DeviceCardActions
import nl.hnogames.domoticz.ui.device.card.LevelFillMath
import kotlin.math.roundToInt

/**
 * Pure maths of the level slider of the detail sheet. The slider uses the device's own scale (0..[sliderMax]) and never
 * inverts it: a % blind at 100 is a full slider, as on the card.
 */
object LevelSliderMath {
    const val DEFAULT_MAX = 100

    /** The device max capped at [DeviceCardActions.MAX_SENT_LEVEL] (what a send is limited to); 0 or less means 100. */
    @JvmStatic
    fun sliderMax(deviceMax: Int): Int = if (deviceMax <= 0) DEFAULT_MAX else minOf(deviceMax, DeviceCardActions.MAX_SENT_LEVEL)

    /** [value] rounded to a multiple of [step] and clamped to 0..[max]; a step below 1 counts as 1. */
    @JvmStatic
    @JvmOverloads
    fun clampToStep(value: Float, max: Int, step: Int = 1): Int {
        val s = step.coerceAtLeast(1)
        if (value.isNaN()) return 0
        val top = max.coerceAtLeast(0)
        val rounded = (value / s).roundToInt() * s
        // the top itself is always reachable, also when it is not a multiple of the step
        return if (value >= top) top else rounded.coerceIn(0, top)
    }

    /** The slider position of a raw device level. */
    @JvmStatic
    fun toSlider(raw: Int, deviceMax: Int): Float = raw.coerceIn(0, sliderMax(deviceMax)).toFloat()

    /** The raw device level of a slider position, to be sent. */
    @JvmStatic
    @JvmOverloads
    fun toRaw(slider: Float, deviceMax: Int, step: Int = 1): Int = clampToStep(slider, sliderMax(deviceMax), step)

    /** The percentage shown next to the slider: the same number the card announces as its state ("N percent"). */
    @JvmStatic
    fun percent(level: Level): Int = LevelFillMath.percent(level.fraction)

    /**
     * The percentage of the slider track a raw value sits at: on the same capped scale as [toSlider] and [sliderMax],
     * so the label always follows the thumb (raw 50 of a device max of 255 is half the track, 50).
     */
    @JvmStatic
    fun percent(raw: Int, deviceMax: Int): Int {
        val max = sliderMax(deviceMax)
        return LevelFillMath.percent(raw.coerceIn(0, max), max)
    }
}
