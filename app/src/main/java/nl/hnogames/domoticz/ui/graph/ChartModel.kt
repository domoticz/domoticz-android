package nl.hnogames.domoticz.ui.graph

/** How a series is drawn: a plain line, a stepped line (counters, rain) or a line with a filled area below it. */
enum class SeriesStyle { LINE, STEP, AREA }

/** The axis a series asks for; [AxisAssign] decides what is actually used. */
enum class AxisHint { LEFT, RIGHT }

/** Whether the sum of a series is meaningful: never, in every range (rain) or only in week/month/year (counter usage). */
enum class TotalPolicy { NONE, ALWAYS, LONG_RANGES }

/**
 * One drawn series. [t] is server time read as UTC epoch millis (as in SparkMath.parseDate), oldest first, and [v] the
 * values, both exact (Long and Double, no Float). [lo] and [hi] are the min/max band, null for a series without one; they
 * have the size of [t], a point without a band of its own has lo = hi = v. [unit] is "" when the server does not tell.
 */
class ChartSeries(
    val id: String,
    val unit: String,
    val axisHint: AxisHint,
    val style: SeriesStyle,
    val t: LongArray,
    val v: DoubleArray,
    val lo: DoubleArray? = null,
    val hi: DoubleArray? = null,
    val total: TotalPolicy = TotalPolicy.NONE
) {
    val size: Int get() = t.size

    /** The same series with other points; the size of [lo] and [hi] must follow [t]. */
    fun withPoints(t: LongArray, v: DoubleArray, lo: DoubleArray? = null, hi: DoubleArray? = null): ChartSeries =
        ChartSeries(id, unit, axisHint, style, t, v, lo, hi, total)
}
