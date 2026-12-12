package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticz.speech.SwitchResponse
import nl.hnogames.domoticz.ui.device.DeviceJson
import java.util.concurrent.ConcurrentHashMap

/**
 * How one colour value goes to the server: an RGB colour as `setcolbrightnessvalue` with m:3 JSON when the device
 * reports a `Color` field, else (or when the server refused the JSON) as a hue; a kelvin value as setkelvinlevel.
 */
sealed interface ColorSendPlan {
    /** m:3 JSON of this colour ([ColorCommands] builds it with ColorJson) and the brightness in percent. */
    data class Json(val r: Int, val g: Int, val b: Int, val brightness: Int) : ColorSendPlan

    data class Hue(val hue: Int, val brightness: Int, val white: Boolean) : ColorSendPlan

    data class Kelvin(val value: Int) : ColorSendPlan

    /** What an explicit Set sends: the colour (when one is staged) and the level (when it changed and no colour carries it). */
    data class SetPlan(val sendColour: Boolean, val sendLevel: Boolean)

    companion object {
        /** An RGB colour (JSON or hue) carries the brightness; a kelvin value, or no colour at all, needs the level on its own. */
        fun setPlan(value: ColorValue?, brightnessChanged: Boolean): SetPlan =
            SetPlan(value != null, brightnessChanged && value !is ColorValue.Rgb)

        fun of(value: ColorValue, brightness: Int, jsonCapable: Boolean): ColorSendPlan = when (value) {
            is ColorValue.Kelvin -> Kelvin(value.value)
            is ColorValue.Rgb -> {
                val argb = value.argb
                if (argb == ColorCommands.WHITE) Hue(hueOf(argb), brightness, true)
                else if (jsonCapable) Json(ColorCommands.red(argb), ColorCommands.green(argb), ColorCommands.blue(argb), brightness)
                else Hue(hueOf(argb), brightness, false)
            }
        }

        /** The plan to try when the JSON one failed: the same colour as a hue. Nothing for the others. */
        fun fallback(plan: ColorSendPlan): ColorSendPlan? = when (plan) {
            is Json -> Hue(hueOf(0xFF000000.toInt() or (plan.r shl 16) or (plan.g shl 8) or plan.b), plan.brightness, false)
            else -> null
        }

        /**
         * An answer that is not OK, unless it is a refusal of the passcode (another way would be refused too). A transport
         * error is no refusal: the server never answered, so there is nothing to retry or to remember.
         */
        fun shouldFallBack(error: Boolean, result: String?): Boolean {
            if (error) return false
            if (result != null && result.contains("WRONG CODE")) return false
            return !SwitchResponse.isOk(result)
        }

        /** Hue of an ARGB colour in degrees, 0..359 (0 for grey). */
        fun hueOf(argb: Int): Int {
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val d = (max - min).toFloat()
            if (d == 0f) return 0
            val h = when (max) {
                r -> ((g - b) / d) % 6f
                g -> (b - r) / d + 2f
                else -> (r - g) / d + 4f
            } * 60f
            return Math.round(if (h < 0f) h + 360f else h) % 360
        }

        /** The raw device level of [percent] (1..100) on a scale of 0..[max]; a [max] of 0 or less counts as 100; never 0, which would switch the light off. */
        fun rawLevel(percent: Int, max: Int): Int {
            val top = if (max <= 0) 100 else max
            return Math.round(percent.coerceIn(1, 100) * top / 100f).coerceAtLeast(1)
        }

        /** The device level (0..[max]) as a percentage, 1..100; level 0 (off, or unknown) gives 100 so a colour turns the lamp on bright. */
        fun brightnessPercent(level: Int, max: Int): Int {
            if (level <= 0) return 100
            val top = if (max <= 0) 100 else max
            return Math.round(level.coerceIn(0, top) * 100f / top).coerceIn(1, 100)
        }
    }
}

/** What this run learned about which devices take the JSON colour: a device whose JSON failed uses the hue from then on. */
internal object ColorJsonSupport {
    private val failed = ConcurrentHashMap.newKeySet<String>()

    private fun key(serverId: String, idx: Int) = "$serverId/$idx"

    fun markFailed(serverId: String, idx: Int) {
        failed.add(key(serverId, idx))
    }

    fun hasFailed(serverId: String, idx: Int): Boolean = failed.contains(key(serverId, idx))

    fun clear() = failed.clear()

    /** Whether the device JSON has a `Color` field and the JSON colour did not fail before. */
    fun capable(deviceJson: String?, serverId: String, idx: Int): Boolean =
        DeviceJson.parse(deviceJson).has("Color") && !hasFailed(serverId, idx)
}
