package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.detail.LevelSliderMath
import nl.hnogames.domoticz.ui.device.detail.SetpointSpec
import java.math.BigDecimal
import kotlin.math.abs

enum class VoiceUnit { NONE, PERCENT, DEGREES }

/** A number heard with the unit said after it. */
data class VoiceValue(val number: BigDecimal, val unit: VoiceUnit) {
    private companion object {
        const val MAX_SCALE = 40
    }

    /** "40 %", "21.5°", or the bare number. Locale independent. */
    fun display(): String {
        // a number with a huge exponent would make a huge plain text: it is shown in the short scientific form
        val n = if (number.scale() > MAX_SCALE || number.scale() < -MAX_SCALE) number.toString()
        else number.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()
        return when (unit) {
            VoiceUnit.NONE -> n
            VoiceUnit.PERCENT -> "$n %"
            VoiceUnit.DEGREES -> "$n°"
        }
    }
}

/** The folded words that stand for a unit (the folded text has "%" and "°" as words of their own). */
data class VoiceUnits(val percent: Set<String>, val degrees: Set<String>) {
    companion object {
        @JvmField
        val NONE = VoiceUnits(emptySet(), emptySet())
    }
}

/** Why a heard value cannot be set. */
enum class VoiceValueProblem { LEVEL_RANGE, LEVEL_WHOLE, SETPOINT_RANGE, SETPOINT_STEP, NOT_SETTABLE }

/** Pure: a heard value and whether a device can take it. */
object VoiceValues {
    private const val STEP_EPS = 1e-6

    /** The words as a number with an optional last word that names the unit; null when it is not a number. */
    @JvmStatic
    fun value(tokens: List<String>, words: VoiceNumberWords, units: VoiceUnits): VoiceValue? {
        var unit = VoiceUnit.NONE
        var number = tokens
        val last = tokens.lastOrNull()
        if (last != null && last in units.percent) {
            unit = VoiceUnit.PERCENT
            number = tokens.dropLast(1)
        } else if (last != null && last in units.degrees) {
            unit = VoiceUnit.DEGREES
            number = tokens.dropLast(1)
        }
        val n = VoiceNumbers.parse(number, words) ?: return null
        return VoiceValue(n, unit)
    }

    /** The raw level for [pct] percent of the slider scale of a device (see [LevelSliderMath.sliderMax]), rounded half up. */
    @JvmStatic
    fun levelRaw(pct: Int, maxDimLevel: Int): Int {
        val max = LevelSliderMath.sliderMax(maxDimLevel)
        return (pct * max * 2 + 100) / 200
    }

    /** A level is a whole number from 0 to 100; null when it is. */
    @JvmStatic
    fun level(value: BigDecimal): VoiceValueProblem? = when {
        value.signum() < 0 || value > BigDecimal(100) -> VoiceValueProblem.LEVEL_RANGE
        value.stripTrailingZeros().scale() > 0 -> VoiceValueProblem.LEVEL_WHOLE
        else -> null
    }

    /** A setpoint is inside the range of [spec] and on one of its steps; an off-step value is rejected, not snapped. */
    @JvmStatic
    fun setpoint(value: BigDecimal, spec: SetpointSpec): VoiceValueProblem? {
        if (value < BigDecimal.valueOf(spec.min) || value > BigDecimal.valueOf(spec.maxValue)) return VoiceValueProblem.SETPOINT_RANGE
        val d = value.toDouble()
        return if (abs(d - spec.snap(d)) < STEP_EPS) null else VoiceValueProblem.SETPOINT_STEP
    }
}
