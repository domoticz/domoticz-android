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
 * have the size of [t], a point without a band of its own has lo = hi = v. [unit] is "" when the server does not tell; the
 * UI fills it in with [withUnit], and that must happen before [AxisAssign] runs, because it groups the series by unit (all
 * series with a blank unit would share one axis).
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
    val total: TotalPolicy = TotalPolicy.NONE,
    val overlay: Boolean = false
) {
    val size: Int get() = t.size

    /** The id of the series this one belongs to: its own id, or for a last year [overlay] the id without [PaletteSlots.LAST_YEAR_SUFFIX]. */
    val baseId: String get() = if (overlay) PaletteSlots.baseId(id) else id

    /** The median step of [t] (see [Downsample.medianStep]), computed once: touch handling asks for it on every move. */
    val medianStep: Long by lazy { Downsample.medianStep(t) }

    /**
     * The runs of [t] without a gap (see [Downsample.segments]) by the median step of the whole series, computed once. A
     * window of the series uses these runs, so a gap stays a gap at every zoom, and a small window does not bridge one.
     */
    val runs: List<IntRange> by lazy { Downsample.segments(t, medianStep) }

    /** The same series with another [unit]. Call before [AxisAssign] runs. */
    fun withUnit(unit: String): ChartSeries = ChartSeries(id, unit, axisHint, style, t, v, lo, hi, total, overlay)

    /** The same series under another [id], and when given in another [style] or on another axis (a compare view names a line after its device). */
    fun withId(id: String, style: SeriesStyle = this.style, axisHint: AxisHint = this.axisHint): ChartSeries =
        ChartSeries(id, unit, axisHint, style, t, v, lo, hi, total, overlay)

    /** The same series with other points; the size of [lo] and [hi] must follow [t]. */
    fun withPoints(t: LongArray, v: DoubleArray, lo: DoubleArray? = null, hi: DoubleArray? = null): ChartSeries =
        ChartSeries(id, unit, axisHint, style, t, v, lo, hi, total, overlay)
}
