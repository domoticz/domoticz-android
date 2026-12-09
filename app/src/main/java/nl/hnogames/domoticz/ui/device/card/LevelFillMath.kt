package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceKey
import kotlin.math.roundToInt

/** Horizontal extent of the fill, in view pixels. */
data class FillSpan(val left: Float, val right: Float) {
    val isEmpty: Boolean get() = right <= left
}

/** Pure maths of the level fill, so it runs as a plain JVM test. */
object LevelFillMath {
    /** NaN and negative values give 0, values above 1 give 1. */
    fun clamp(fraction: Float): Float = when {
        fraction.isNaN() || fraction < 0f -> 0f
        fraction > 1f -> 1f
        else -> fraction
    }

    /** The fill starts at the start edge: the left in LTR, the right in RTL. */
    fun span(width: Float, fraction: Float, rtl: Boolean): FillSpan {
        val filled = width * clamp(fraction)
        return if (rtl) FillSpan(width - filled, width) else FillSpan(0f, filled)
    }

    /** 0..100, rounded: 7 of 15 is 47. */
    fun percent(fraction: Float): Int = (clamp(fraction) * 100f).roundToInt()

    fun percent(raw: Int, max: Int): Int = if (max <= 0) 0 else percent(raw.toFloat() / max)

    /** Animate only when the same card is bound again; a new key (a recycled holder) jumps. */
    fun shouldAnimate(prevKey: DeviceKey?, newKey: DeviceKey, animatorsEnabled: Boolean): Boolean =
        animatorsEnabled && prevKey != null && prevKey == newKey
}
