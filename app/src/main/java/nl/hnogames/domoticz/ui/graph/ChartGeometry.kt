package nl.hnogames.domoticz.ui.graph

/**
 * The mapping of the plot: time [t0]..[t1] runs over [left]..[right] and a value axis over [bottom]..[top]. The one place
 * that maps, shared by drawing and touch handling. No Android types.
 */
class PlotMap(val t0: Long, val t1: Long, val left: Float, val right: Float, val top: Float, val bottom: Float) {
    private val span = (t1 - t0).coerceAtLeast(1L).toDouble()
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    /** The pixel of time [t]. */
    fun x(t: Long): Float = (left + (t - t0) / span * width).toFloat()

    /** The time at pixel [x] (rounded to a millisecond; [t0] for a plot without width). */
    fun t(x: Float): Long = ChartHit.xToT(x.toDouble(), left.toDouble(), width.toDouble(), t0, t1)

    /** The pixel of value [v] on an axis that runs from [lo] to [hi]. */
    fun y(v: Double, lo: Double, hi: Double): Float {
        val s = (hi - lo).let { if (it > 0.0) it else 1.0 }
        return (bottom - (v - lo) / s * height).toFloat()
    }
}

/** The point to pixel geometry of the lines, areas and bands as flat x, y arrays; the renderer only turns them into paths. No Android types. */
object ChartGeometry {
    /**
     * The corners of a line through the points of [s]. [step] steps first: horizontal to the next time, then vertical, so
     * every point after the first gives two corners. A lone point gets a second corner a hair to the right, so round caps draw a dot.
     */
    @JvmStatic
    fun lineVertices(s: ChartSeries, step: Boolean, m: PlotMap, lo: Double, hi: Double): FloatArray {
        val n = s.size
        if (n == 0) return FloatArray(0)
        val out = FloatArray(2 * (if (step) 2 * n - 1 else n) + if (n == 1) 2 else 0)
        var k = 0
        var py = 0f
        for (i in 0 until n) {
            val x = m.x(s.t[i])
            val y = m.y(s.v[i], lo, hi)
            if (i > 0 && step) { out[k++] = x; out[k++] = py }
            out[k++] = x
            out[k++] = y
            py = y
        }
        if (n == 1) { out[k++] = out[0] + 0.01f; out[k] = out[1] }
        return out
    }

    /** The pixel the area under a line is closed to: the zero line, kept inside the axis [lo]..[hi]. */
    @JvmStatic
    fun areaBase(m: PlotMap, lo: Double, hi: Double): Float = m.y(0.0.coerceIn(lo, hi), lo, hi)

    /** The polygon of the area between the line of [s] and the [areaBase]: up from the base at the first point, along the line, down to the base at the last. */
    @JvmStatic
    fun areaVertices(s: ChartSeries, m: PlotMap, lo: Double, hi: Double): FloatArray {
        val n = s.size
        if (n == 0) return FloatArray(0)
        val base = areaBase(m, lo, hi)
        val out = FloatArray(2 * (n + 2))
        var k = 0
        out[k++] = m.x(s.t[0]); out[k++] = base
        for (i in 0 until n) { out[k++] = m.x(s.t[i]); out[k++] = m.y(s.v[i], lo, hi) }
        out[k++] = m.x(s.t[n - 1]); out[k] = base
        return out
    }

    /** The polygon of the min/max band of [s] (which must have [ChartSeries.lo] and [ChartSeries.hi]): along the highs, back along the lows. */
    @JvmStatic
    fun bandVertices(s: ChartSeries, m: PlotMap, lo: Double, hi: Double): FloatArray {
        val n = s.size
        val l = s.lo ?: return FloatArray(0)
        val h = s.hi ?: return FloatArray(0)
        val out = FloatArray(4 * n)
        var k = 0
        for (i in 0 until n) { out[k++] = m.x(s.t[i]); out[k++] = m.y(h[i], lo, hi) }
        for (i in n - 1 downTo 0) { out[k++] = m.x(s.t[i]); out[k++] = m.y(l[i], lo, hi) }
        return out
    }

    /**
     * The width of an axis gutter that never shrinks while the data stays the same: [prev] (the widest so far, null for the
     * first call) or [now] (the label width of the current window), whichever is wider; null when there is no axis ([now] null).
     */
    @JvmStatic
    fun gutter(prev: Float?, now: Float?): Float? = if (now == null) null else maxOf(prev ?: 0f, now)
}
