package nl.hnogames.domoticz.ui.graph

/** One series at a touched time: the point [index] of series [id], its time [t] and value [v], and its band when it has one. */
class HitItem(val id: String, val index: Int, val t: Long, val v: Double, val lo: Double?, val hi: Double?)

/** What a touch finds: the [t] of the snapped point of the first (primary) series and every series that has a point close to it. */
class HitResult(val t: Long, val items: List<HitItem>)

/** Finding the point under a touch, and the pixel to time mapping of the plot. No Android types. */
object ChartHit {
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
     * The point of [s] for a touch snapped to time [x]: the nearest one when it is within half a step of [s] (its median
     * step), else null (the series has a gap there, or ends). A series of one point matches only at its own time. [s] must be
     * the raw series, not a downsampled one: a reduced line has wider steps, so the half step would be too wide.
     */
    @JvmStatic
    fun match(s: ChartSeries, x: Long): Int? {
        val i = nearest(s.t, x)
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
    fun hit(series: List<ChartSeries>, x: Long): HitResult? {
        val primary = series.firstOrNull { it.size > 0 } ?: return null
        val pi = nearest(primary.t, x)
        val t = primary.t[pi]
        val items = ArrayList<HitItem>(series.size)
        for (s in series) {
            if (s === primary) {
                items.add(item(s, pi))
                continue
            }
            match(s, t)?.let { items.add(item(s, it)) }
        }
        return HitResult(t, items)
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
