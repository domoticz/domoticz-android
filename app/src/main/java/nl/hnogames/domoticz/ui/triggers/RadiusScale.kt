package nl.hnogames.domoticz.ui.triggers

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Non-linear (logarithmic) slider for the geofence radius: position 0..1 maps to 50..10000 m, so small radii get fine control.
 * Metres are rounded to steps (10 m under 200, 50 under 1000, 100 under 2000, 250 under 5000, else 500), which makes
 * [TriggerRadius.DEFAULT] (400) reachable exactly.
 */
object RadiusScale {
    private val min = TriggerRadius.MIN.toDouble()
    private val max = TriggerRadius.MAX.toDouble()
    private val span = ln(max / min)

    fun stepFor(metres: Double): Int = when {
        metres < 200 -> 10
        metres < 1000 -> 50
        metres < 2000 -> 100
        metres < 5000 -> 250
        else -> 500
    }

    /** Metres for slider [position] (clamped to 0..1), rounded to a step and within [TriggerRadius.RANGE]. Never decreases as [position] grows. */
    fun toMetres(position: Double): Int {
        val p = if (position.isNaN()) 0.0 else position.coerceIn(0.0, 1.0)
        val raw = min * (max / min).pow(p)
        val step = stepFor(raw)
        return ((raw / step).roundToInt() * step).coerceIn(TriggerRadius.MIN, TriggerRadius.MAX)
    }

    /** Slider position (0..1) of [metres] (clamped to the range). */
    fun toPosition(metres: Int): Double =
        (ln(metres.coerceIn(TriggerRadius.MIN, TriggerRadius.MAX) / min) / span).coerceIn(0.0, 1.0)
}
