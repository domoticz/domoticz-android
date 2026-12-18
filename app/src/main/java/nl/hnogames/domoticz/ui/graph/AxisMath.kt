package nl.hnogames.domoticz.ui.graph

import java.math.BigDecimal
import java.math.RoundingMode

/** The ticks of a value axis: [ticks] ascending, evenly [step] apart, and the [decimals] its labels need. The axis runs from [lo] to [hi]. */
class AxisTicks(val ticks: DoubleArray, val step: Double, val decimals: Int) {
    val lo: Double get() = ticks.first()
    val hi: Double get() = ticks.last()
    val isEmpty: Boolean get() = ticks.isEmpty()
}

/** Value axis math: a nice step (1, 2 or 5 times a power of ten), ticks that cover the data, labels without float drift. No Android types. */
object AxisMath {
    const val DEFAULT_MAX_TICKS = 6
    private const val EPS = 1e-9
    private val MANTISSAS = intArrayOf(1, 2, 5)

    /** The step number [index]: 0 is 1, 1 is 2, 2 is 5, 3 is 10, -1 is 0.5 and so on. As a decimal, so 0.1 is 0.1. */
    private fun stepOf(index: Int): Double =
        BigDecimal(MANTISSAS[Math.floorMod(index, 3)]).scaleByPowerOfTen(Math.floorDiv(index, 3)).toDouble()

    /** The smallest nice step that is at least [rough] (a step of 1, 2 or 5 times 10^n). [rough] must be above zero and finite. */
    private fun niceIndex(rough: Double): Int {
        val n = Math.floor(Math.log10(rough)).toInt()
        var i = 3 * n - 3
        while (stepOf(i) < rough * (1 - EPS)) i++
        return i
    }

    /** A nice step to cut [span] into at most [intervals] pieces: 1, 2 or 5 times 10^n. A span of zero or less gives 1. */
    @JvmStatic
    fun niceStep(span: Double, intervals: Int): Double {
        if (!(span > 0.0) || span.isInfinite() || intervals < 1) return 1.0
        return stepOf(niceIndex(span / intervals))
    }

    /**
     * The ticks for data from [min] to [max], at most [maxTicks] (at least 3: a range that holds zero needs three to be covered) of them, covering min..max. A flat range
     * (min == max) is padded: 10% each side, or -1..1 around zero. [includeZero] widens the range to hold zero (rain,
     * stepped counters). Ticks are exact decimals (0.1 * 3 is 0.3, not 0.30000000000000004). Empty for a range that is not finite or whose span overflows.
     */
    @JvmStatic
    @JvmOverloads
    fun ticks(min: Double, max: Double, maxTicks: Int = DEFAULT_MAX_TICKS, includeZero: Boolean = false): AxisTicks {
        if (min.isNaN() || max.isNaN() || min.isInfinite() || max.isInfinite()) return AxisTicks(DoubleArray(0), 1.0, 0)
        var lo = minOf(min, max)
        var hi = maxOf(min, max)
        if (includeZero) {
            lo = minOf(lo, 0.0)
            hi = maxOf(hi, 0.0)
        }
        if (hi - lo <= 0.0) {
            if (lo == 0.0) {
                hi = 1.0
                if (!includeZero) lo = -1.0
            } else {
                val pad = Math.abs(lo) * 0.1
                lo -= pad
                hi += pad
            }
        }
        if (!(hi - lo).isFinite()) return AxisTicks(DoubleArray(0), 1.0, 0) // the span overflows
        val limit = maxTicks.coerceAtLeast(3)
        var index = niceIndex((hi - lo) / (limit - 1))
        val last = index + 60 // a safety stop; a larger step than the range always covers it with 3 ticks
        var step = stepOf(index)
        var k0 = Math.floor(lo / step + EPS).toLong()
        var k1 = Math.ceil(hi / step - EPS).toLong()
        while (k1 - k0 + 1 > limit && index < last) {
            index++
            step = stepOf(index)
            k0 = Math.floor(lo / step + EPS).toLong()
            k1 = Math.ceil(hi / step - EPS).toLong()
        }
        val stepDecimal = BigDecimal.valueOf(step)
        val out = DoubleArray((k1 - k0 + 1).toInt()) { stepDecimal.multiply(BigDecimal.valueOf(k0 + it)).toDouble() }
        return AxisTicks(out, step, decimalsFor(step))
    }

    /** The decimals a label needs for ticks [step] apart: 0.25 gives 2, 0.5 gives 1, 2 and 200 give 0. */
    @JvmStatic
    fun decimalsFor(step: Double): Int {
        if (!(step > 0.0) || step.isInfinite()) return 0
        return BigDecimal.valueOf(step).stripTrailingZeros().scale().coerceAtLeast(0)
    }

    /** [v] with [decimals] decimals, rounded half up, no exponent, no "-0"; "" for NaN or infinity. [separator] replaces the decimal point. */
    @JvmStatic
    @JvmOverloads
    fun label(v: Double, decimals: Int, separator: Char = '.'): String {
        if (v.isNaN() || v.isInfinite()) return ""
        val s = BigDecimal.valueOf(v).setScale(decimals.coerceAtLeast(0), RoundingMode.HALF_UP).toPlainString()
        return if (separator == '.') s else s.replace('.', separator)
    }
}
