package nl.hnogames.domoticz.ui.device.color

import androidx.annotation.StringRes
import nl.hnogames.domoticz.R

/** A spoken name for a colour value (for the description of a chip): one of ten hues, or a cool, neutral or warm white. */
object ColorNames {
    @StringRes
    fun of(v: ColorValue): Int = when (v) {
        is ColorValue.Kelvin -> when {
            v.value < 30 -> R.string.color_name_cool_white
            v.value <= 70 -> R.string.color_name_neutral_white
            else -> R.string.color_name_warm_white
        }
        is ColorValue.Rgb -> rgb(v.argb)
    }

    @StringRes
    private fun rgb(argb: Int): Int {
        val r = ColorCommands.red(argb)
        val g = ColorCommands.green(argb)
        val b = ColorCommands.blue(argb)
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        // a near-black grey is black, not a neutral white
        if (max / 255f < 0.15f) return R.string.color_name_black
        if ((max - min) / max.toFloat() < 0.15f) return R.string.color_name_neutral_white
        return when (ColorSendPlan.hueOf(argb)) {
            in 15 until 45 -> R.string.color_name_orange
            in 45 until 70 -> R.string.color_name_yellow
            in 70 until 100 -> R.string.color_name_lime
            in 100 until 160 -> R.string.color_name_green
            in 160 until 200 -> R.string.color_name_cyan
            in 200 until 255 -> R.string.color_name_blue
            in 255 until 285 -> R.string.color_name_purple
            in 285 until 325 -> R.string.color_name_magenta
            in 325 until 345 -> R.string.color_name_pink
            else -> R.string.color_name_red
        }
    }
}
