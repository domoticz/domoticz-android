package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.ui.device.color.ColorLightMode
import nl.hnogames.domoticz.ui.device.color.ColorValue

/**
 * The stored form of a [RoutineCommand.COLOR] action: [RoutineAction.color] is "rgb:RRGGBB" or "kelvin:N" (0..100, as
 * the server takes it) and [RoutineAction.value] the brightness in percent. Anything else is refused, never guessed;
 * the stored string stays as it is.
 */
object RoutineColor {
    private const val RGB = "rgb:"
    private const val KELVIN = "kelvin:"
    private val hex = Regex("[0-9A-Fa-f]{6}")
    private val digits = Regex("[0-9]{1,3}")

    fun encode(value: ColorValue): String = when (value) {
        is ColorValue.Rgb -> RGB + (value.argb and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()
        is ColorValue.Kelvin -> KELVIN + value.value
    }

    fun decode(stored: String?): ColorValue? = when {
        stored == null -> null
        stored.startsWith(RGB) -> stored.removePrefix(RGB).takeIf { hex.matches(it) }
            ?.let { ColorValue.Rgb(0xFF000000.toInt() or it.toInt(16)) }
        stored.startsWith(KELVIN) -> stored.removePrefix(KELVIN).takeIf { digits.matches(it) }?.toInt()
            ?.takeIf { it <= 100 }?.let { ColorValue.Kelvin(it) }
        else -> null
    }

    /** The brightness of a colour action, a whole 1..100. */
    fun brightness(value: Double?): Int? = value?.takeIf { it % 1.0 == 0.0 && it in 1.0..100.0 }?.toInt()

    fun supports(mode: ColorLightMode, value: ColorValue): Boolean = when (value) {
        is ColorValue.Rgb -> mode.hasPalette
        is ColorValue.Kelvin -> mode.hasKelvin
    }
}
