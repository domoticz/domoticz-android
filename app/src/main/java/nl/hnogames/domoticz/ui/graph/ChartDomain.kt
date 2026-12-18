package nl.hnogames.domoticz.ui.graph

/** What a chart shows of its series inside a time window. No Android types. */
object ChartDomain {
    /**
     * [s] cut to the window [t0]..[t1], plus the one point before and the one after it, so a line still reaches the edge.
     * The same series when nothing is cut; an empty series when no point is near the window.
     */
    @JvmStatic
    fun window(s: ChartSeries, t0: Long, t1: Long): ChartSeries {
        if (s.size == 0) return s
        val a = (ChartHit.lowerBound(s.t, t0) - 1).coerceAtLeast(0)
        val b = (ChartHit.upperBound(s.t, t1) + 1).coerceAtMost(s.size)
        if (a == 0 && b == s.size) return s
        if (a >= b) return s.withPoints(LongArray(0), DoubleArray(0), s.lo?.let { DoubleArray(0) }, s.hi?.let { DoubleArray(0) })
        return s.withPoints(s.t.copyOfRange(a, b), s.v.copyOfRange(a, b), s.lo?.copyOfRange(a, b), s.hi?.copyOfRange(a, b))
    }

    /**
     * The drawable runs of [s] in the window [t0]..[t1]: the runs of the FULL series (by its median step, see [ChartSeries.runs]) cut to
     * the window (plus the one point each side, as [window]) and each reduced to its share of [threshold] points. A gap of the
     * full series stays a gap at every zoom, and a window of a few points does not bridge it. No sorting per call.
     */
    @JvmStatic
    fun runs(s: ChartSeries, t0: Long, t1: Long, threshold: Int): List<ChartSeries> {
        if (s.size == 0) return emptyList()
        val a = (ChartHit.lowerBound(s.t, t0) - 1).coerceAtLeast(0)
        val b = (ChartHit.upperBound(s.t, t1) + 1).coerceAtMost(s.size)
        if (a >= b) return emptyList()
        val out = ArrayList<ChartSeries>(2)
        for (r in s.runs) {
            val from = maxOf(r.first, a)
            val to = minOf(r.last + 1, b)
            if (from >= to) continue
            val piece = if (from == 0 && to == s.size) s else s.withPoints(
                s.t.copyOfRange(from, to), s.v.copyOfRange(from, to), s.lo?.copyOfRange(from, to), s.hi?.copyOfRange(from, to)
            )
            out.add(Downsample.run(piece, Downsample.shareOf(threshold, to - from, b - a)))
        }
        return out
    }

    /** The lowest and highest value (the band counts) of the points of [series] with a time in [t0]..[t1], as [min, max]; null when there are none. NaN is ignored. */
    @JvmStatic
    fun extent(series: List<ChartSeries>, t0: Long, t1: Long): DoubleArray? {
        var mn = Double.POSITIVE_INFINITY
        var mx = Double.NEGATIVE_INFINITY
        for (s in series) {
            val a = ChartHit.lowerBound(s.t, t0)
            val b = ChartHit.upperBound(s.t, t1)
            for (i in a until b) {
                val v = s.v[i]
                if (v.isFinite()) { if (v < mn) mn = v; if (v > mx) mx = v }
                val lo = s.lo?.get(i)
                if (lo != null && lo.isFinite() && lo < mn) mn = lo
                val hi = s.hi?.get(i)
                if (hi != null && hi.isFinite() && hi > mx) mx = hi
            }
        }
        return if (mn > mx) null else doubleArrayOf(mn, mx)
    }

    /**
     * The value axis of [series] in [t0]..[t1], widened to hold [extra] values (a threshold). Stepped series (counters, rain)
     * start at zero. No points: the ticks of 0..1.
     */
    @JvmStatic
    fun axis(series: List<ChartSeries>, t0: Long, t1: Long, extra: DoubleArray, maxTicks: Int): AxisTicks {
        val e = extent(series, t0, t1)
        var mn = e?.get(0) ?: Double.NaN
        var mx = e?.get(1) ?: Double.NaN
        for (x in extra) {
            if (!x.isFinite()) continue
            if (mn.isNaN() || x < mn) mn = x
            if (mx.isNaN() || x > mx) mx = x
        }
        if (mn.isNaN() || mx.isNaN()) { mn = 0.0; mx = 1.0 }
        return AxisMath.ticks(mn, mx, maxTicks, series.any { it.style == SeriesStyle.STEP })
    }
}
