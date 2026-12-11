package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticzapi.DomoticzValues
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The bounds and step of a setpoint, resolved: [min] and [max] are never inverted, [step] is positive, and the range
 * is a whole number of steps, so [maxValue] (the last stop) can be below the reported max.
 */
class SetpointSpec internal constructor(val min: Double, val step: Double, val steps: Int) {
    /** The last stop of the slider. */
    val maxValue: Double get() = valueAt(steps)

    /** Digits after the decimal point of [step]: 0.5 gives 1, 1 gives 0, 0.25 gives 2. */
    val decimals: Int get() = SetpointMath.decimals(step)

    /** The value of stop [index], without float noise (0.1 steps from 15.0 give 15.3, not 15.299999999999999). */
    fun valueAt(index: Int): Double {
        val i = index.coerceIn(0, steps)
        return BigDecimal.valueOf(min).add(BigDecimal.valueOf(step).multiply(BigDecimal(i))).toDouble()
    }

    /** The stop nearest to [value], clamped to the range; NaN gives the middle stop. */
    fun indexOf(value: Double): Int =
        if (value.isNaN()) steps / 2 else ((value - min) / step).roundToInt().coerceIn(0, steps)

    /** [value] snapped to a stop from [min] and clamped; NaN starts at the middle of the range. */
    fun snap(value: Double): Double = valueAt(indexOf(value))

    /** One step up, stopping at the last stop. */
    fun plus(value: Double): Double = valueAt(indexOf(value) + 1)

    /** One step down, stopping at [min]. */
    fun minus(value: Double): Double = valueAt(indexOf(value) - 1)

    /** [value] with the decimals of the step ("21.0" for step 0.5 shows "21.0", for step 1 shows "21"). Locale independent. */
    fun format(value: Double): String =
        if (value.isNaN() || value.isInfinite()) "" else BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).toPlainString()
}

/** Pure maths of the setpoint control of the detail sheet. */
object SetpointMath {
    const val DEFAULT_STEP = 0.5

    /** The most stops a setpoint range gets; a thermostat has tens, never thousands. */
    const val MAX_STEPS = 1000

    /**
     * Resolves the bounds of [control]: the device's own min and max, else [prefMin] and [prefMax] (the temperature
     * set preferences). Inverted bounds are swapped and a step that is not positive or not a number becomes [DEFAULT_STEP].
     */
    @JvmStatic
    fun spec(control: nl.hnogames.domoticz.ui.device.DeviceControl.Setpoint, prefMin: Double, prefMax: Double): SetpointSpec =
        spec(control.min ?: prefMin, control.max ?: prefMax, control.step)

    @JvmStatic
    fun spec(min: Double, max: Double, step: Double): SetpointSpec {
        val lo = if (min.isFinite()) min else 0.0
        val hi = if (max.isFinite()) max else lo
        val a = minOf(lo, hi)
        val b = maxOf(lo, hi)
        val s = if (step.isFinite() && step > 0.0) step else DEFAULT_STEP
        // the small epsilon keeps (1.0 - 0.0) / 0.1 = 10.000000000000002 from losing or gaining a stop
        val count = floor((b - a) / s + 1e-9)
        // a range of absurd size (huge bounds, a tiny step) would make a slider with millions of stops: the step grows to fit
        if (!count.isFinite() || count > MAX_STEPS) return SetpointSpec(a, b / MAX_STEPS - a / MAX_STEPS, MAX_STEPS)
        return SetpointSpec(a, s, count.toInt().coerceAtLeast(0))
    }

    internal fun decimals(step: Double): Int =
        BigDecimal.valueOf(step).stripTrailingZeros().scale().coerceAtLeast(0)

    /**
     * The `DomoticzValues.Device.Thermostat.Action` of a send: plus when raising or equal, min when lowering (as the
     * dialogs do, against the setpoint the device had).
     */
    @JvmStatic
    fun action(old: Double, new: Double): Int =
        if (new < old) DomoticzValues.Device.Thermostat.Action.MIN else DomoticzValues.Device.Thermostat.Action.PLUS
}
