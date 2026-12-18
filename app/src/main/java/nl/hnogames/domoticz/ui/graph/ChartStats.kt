package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphRange

/**
 * The numbers of one series over a time window: [min] and [max] with the time of the point that holds them (the band
 * counts), the mean [avg] of the values, the [last] value and its time, and the [total] (null for a series without a
 * total) over [count] points.
 */
class SeriesStats(
    val min: Double, val minT: Long,
    val max: Double, val maxT: Long,
    val avg: Double,
    val last: Double, val lastT: Long,
    val total: Double?,
    val count: Int
)

/**
 * Statistics for the stats row and the screen reader text. Expects the raw series, not a downsampled one: a reduced line
 * has other extremes, means and totals. NaN values are ignored. No Android types.
 */
object ChartStats {
    /** True when the sum of [s] means something in [range]: see [TotalPolicy]. */
    @JvmStatic
    fun hasTotal(s: ChartSeries, range: GraphRange): Boolean = when (s.total) {
        TotalPolicy.ALWAYS -> true
        TotalPolicy.LONG_RANGES -> range != GraphRange.DAY
        TotalPolicy.NONE -> false
    }

    /** The statistics of [s] for the points with a time in [from]..[to] (the whole series by default, a viewport otherwise); null when there are none. */
    @JvmStatic
    @JvmOverloads
    fun of(s: ChartSeries, range: GraphRange, from: Long = Long.MIN_VALUE, to: Long = Long.MAX_VALUE): SeriesStats? {
        val a = ChartHit.lowerBound(s.t, from)
        val b = ChartHit.upperBound(s.t, to)
        if (a >= b) return null
        var mn = Double.POSITIVE_INFINITY
        var mx = Double.NEGATIVE_INFINITY
        var mnT = s.t[a]
        var mxT = s.t[a]
        var sum = 0.0
        var n = 0
        var lastI = -1
        for (i in a until b) {
            val v = s.v[i]
            if (v.isNaN()) continue
            n++
            lastI = i
            val l = minOf(s.lo?.get(i) ?: v, v)
            val h = maxOf(s.hi?.get(i) ?: v, v)
            if (l < mn) { mn = l; mnT = s.t[i] }
            if (h > mx) { mx = h; mxT = s.t[i] }
            sum += v
        }
        if (n == 0) return null
        return SeriesStats(mn, mnT, mx, mxT, sum / n, s.v[lastI], s.t[lastI], if (hasTotal(s, range)) sum else null, n)
    }
}
