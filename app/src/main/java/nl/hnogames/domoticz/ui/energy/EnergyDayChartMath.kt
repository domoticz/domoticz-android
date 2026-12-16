package nl.hnogames.domoticz.ui.energy

/**
 * An uninterrupted stretch of the day chart in pixels: [x] per point and, per layer, the y of its top. Layer 0 is
 * the grid, 1 adds battery from grid, 2 battery from solar, 3 solar (see [StackPoint]). Always at least two points.
 */
class DayRun(val x: FloatArray, val tops: Array<FloatArray>)

/** The pure geometry of [EnergyDayChartView]: no Android types. */
object EnergyDayChartMath {
    const val LAYERS = 4

    /**
     * The runs of [points] for a plot of [left]..[right] x [top]..[bottom] showing [t0]..[t1] horizontally (always
     * left to right) and 0..[maxY] vertically. A run ends at a gap or at a point with a value that is not finite; a
     * run of one point is dropped (there is nothing to fill). Layers never fall below the one under them and values
     * are clamped to the plot, so a stray value cannot draw outside it.
     */
    @JvmStatic
    fun runs(
        points: List<StackPoint>,
        maxY: Float,
        t0: Long,
        t1: Long,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
    ): List<DayRun> {
        if (points.isEmpty() || t1 <= t0 || !(right > left) || !(bottom > top)) return emptyList()
        val max = if (maxY.isFinite() && maxY > 0f) maxY else EnergyChartMath.niceMax(0f)
        val span = (t1 - t0).toDouble()
        fun x(t: Long) = (left + ((t - t0) / span).coerceIn(0.0, 1.0).toFloat() * (right - left))
        fun y(v: Float) = bottom - (v / max).coerceIn(0f, 1f) * (bottom - top)

        val out = ArrayList<DayRun>()
        val cur = ArrayList<StackPoint>()
        fun flush() {
            if (cur.size >= 2) {
                val xs = FloatArray(cur.size) { x(cur[it].t) }
                val tops = Array(LAYERS) { l ->
                    FloatArray(cur.size) { i -> y(layer(cur[i], l)) }
                }
                out.add(DayRun(xs, tops))
            }
            cur.clear()
        }
        for (p in points) {
            if (!isFinite(p)) {
                flush()
                continue
            }
            if (p.gapBefore) flush()
            cur.add(p)
        }
        flush()
        return out
    }

    private fun isFinite(p: StackPoint) = p.g.isFinite() && p.bg.isFinite() && p.bs.isFinite() && p.s.isFinite()

    /** The top of [layer] at [p], at least the top of the layer below. */
    private fun layer(p: StackPoint, layer: Int): Float {
        val g = maxOf(p.g, 0f)
        val bg = maxOf(p.bg, g)
        val bs = maxOf(p.bs, bg)
        return when (layer) {
            0 -> g
            1 -> bg
            2 -> bs
            else -> maxOf(p.s, bs)
        }
    }

    /** The first and last time of the finite points, or null when there is no drawable run of two points. */
    @JvmStatic
    fun timeSpan(points: List<StackPoint>): Pair<Long, Long>? {
        val ts = points.filter { isFinite(it) }.map { it.t }
        if (ts.size < 2) return null
        val lo = ts.min()
        val hi = ts.max()
        return if (hi > lo) lo to hi else null
    }
}
