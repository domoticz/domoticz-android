package nl.hnogames.domoticz.ui.graph

/** One series at a touched time: the point [index] of series [id], its time [t] and value [v], and its band when it has one. */
class HitItem(val id: String, val index: Int, val t: Long, val v: Double, val lo: Double?, val hi: Double?)

/** What a touch finds: the [t] of the snapped point of the first (primary) series and every series that has a point close to it. */
class HitResult(val t: Long, val items: List<HitItem>)

/** Finding the point under a touch, and the pixel to time mapping of the plot. No Android types. */
object ChartHit {
    /** [primaryT] result for no point: a primitive sentinel, so the call never boxes. */
    const val NO_T: Long = Long.MIN_VALUE

    /** The first index of [t] (ascending) whose time is at least [x]; the size when there is none. */
    @JvmStatic
    fun lowerBound(t: LongArray, x: Long): Int {
        var lo = 0
        var hi = t.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (t[mid] < x) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** The first index of [t] whose time is above [x]; the size when there is none. */
    @JvmStatic
    fun upperBound(t: LongArray, x: Long): Int {
        var lo = 0
        var hi = t.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (t[mid] <= x) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** The index of the point of [t] (ascending) nearest to [x]; a tie goes to the earlier point, [x] outside the data clamps to the first or last. -1 for no points. */
    @JvmStatic
    fun nearest(t: LongArray, x: Long): Int {
        if (t.isEmpty()) return -1
        val i = lowerBound(t, x)
        if (i == 0) return 0
        if (i == t.size) return t.size - 1
        return if (x - t[i - 1] <= t[i] - x) i - 1 else i
    }

    /**
     * The index in [a] until [b] of the point of [t] (ascending) with a finite value in [v] nearest to [x]; a tie goes to the earlier
     * point, [x] outside the range clamps to its first or last finite point. -1 when the range has no finite point.
     */
    @JvmStatic
    fun nearest(t: LongArray, v: DoubleArray, x: Long, a: Int, b: Int): Int {
        val from = a.coerceAtLeast(0)
        val to = b.coerceAtMost(t.size)
        if (from >= to) return -1
        val i = lowerBound(t, x).coerceIn(from, to)
        var l = i - 1
        while (l >= from && !v[l].isFinite()) l--
        var r = i
        while (r < to && !v[r].isFinite()) r++
        if (l < from) return if (r < to) r else -1
        if (r >= to) return l
        return if (x - t[l] <= t[r] - x) l else r
    }

    /**
     * The point of [s] for a touch snapped to time [x]: the nearest one when it is within half a step of [s] (its median
     * step), else null (the series has a gap there, or ends). A series of one point matches only at its own time. [s] must be
     * the raw series, not a downsampled one: a reduced line has wider steps, so the half step would be too wide.
     */
    @JvmStatic
    fun match(s: ChartSeries, x: Long): Int? = match(s, x, 0, s.size)

    /** As [match], but only the points [a] until [b] count. The half step is still that of the whole [s]. */
    @JvmStatic
    fun match(s: ChartSeries, x: Long, a: Int, b: Int): Int? {
        val i = nearest(s.t, s.v, x, a, b)
        if (i < 0) return null
        val half = s.medianStep / 2
        return if (Math.abs(s.t[i] - x) <= half) i else null
    }

    private fun item(s: ChartSeries, i: Int) = HitItem(s.id, i, s.t[i], s.v[i], s.lo?.get(i), s.hi?.get(i))

    /**
     * The touch at time [x] on [series] (the visible ones, in order): the first series snaps to its nearest point (always,
     * clamped at the edges), that point's time is the touch time, and each other series is matched there with [match].
     * Null for no series or only series without points.
     */
    @JvmStatic
    fun hit(series: List<ChartSeries>, x: Long): HitResult? = hit(series, x, Long.MIN_VALUE, Long.MAX_VALUE)

    /**
     * As [hit], but only the points with a time in [t0]..[t1] count, on the FULL series (so the median step and gaps are the
     * real ones). A series without a finite point in the window is skipped, and the first series that has one is the primary.
     */
    @JvmStatic
    fun hit(series: List<ChartSeries>, x: Long, t0: Long, t1: Long): HitResult? {
        var primary: ChartSeries? = null
        var pi = -1
        var primaryIdx = -1
        for (k in series.indices) {
            val s = series[k]
            val i = nearest(s.t, s.v, x, lowerBound(s.t, t0), upperBound(s.t, t1))
            if (i >= 0) {
                primary = s
                pi = i
                primaryIdx = k
                break
            }
        }
        if (primary == null) return null
        val t = primary.t[pi]
        val items = ArrayList<HitItem>(series.size)
        for (k in series.indices) {
            val s = series[k]
            if (k == primaryIdx) {
                items.add(item(s, pi))
                continue
            }
            match(s, t, lowerBound(s.t, t0), upperBound(s.t, t1))?.let { items.add(item(s, it)) }
        }
        return HitResult(t, items)
    }

    /**
     * The time [hit] would give as [HitResult.t] for the same arguments, without allocating: the time of the nearest finite point
     * of the first series that has one in [t0]..[t1]; [NO_T] when [hit] gives null.
     */
    @JvmStatic
    fun primaryT(series: List<ChartSeries>, x: Long, t0: Long, t1: Long): Long {
        for (k in series.indices) {
            val s = series[k]
            val i = nearest(s.t, s.v, x, lowerBound(s.t, t0), upperBound(s.t, t1))
            if (i >= 0) return s.t[i]
        }
        return NO_T
    }

    /** The time at pixel [px] of a plot that starts at [left], is [width] wide and shows [t0]..[t1]; rounded to a millisecond. [t0] for a plot without width or span. */
    @JvmStatic
    fun xToT(px: Double, left: Double, width: Double, t0: Long, t1: Long): Long {
        if (!(width > 0.0) || t1 == t0) return t0
        return t0 + Math.round((px - left) / width * (t1 - t0).toDouble())
    }

    /** The pixel of time [t] in the same plot; [left] for a plot without width or span. */
    @JvmStatic
    fun tToX(t: Long, left: Double, width: Double, t0: Long, t1: Long): Double {
        if (!(width > 0.0) || t1 == t0) return left
        return left + (t - t0).toDouble() / (t1 - t0).toDouble() * width
    }
}
