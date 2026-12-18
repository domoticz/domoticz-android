package nl.hnogames.domoticz.ui.graph

/** Points of a line: [t] ascending epoch millis and [v] finite values, of the same size. */
class Points(val t: LongArray, val v: DoubleArray) {
    val size: Int get() = t.size
}

/** Points of a line with a min/max band: [lo] and [hi] have the size of [t]. */
class BandPoints(val t: LongArray, val v: DoubleArray, val lo: DoubleArray, val hi: DoubleArray) {
    val size: Int get() = t.size
}

/**
 * Reducing a series to what the screen can show. [lttb] keeps the shape of a line (largest triangle three buckets, on
 * Long time and Double values), [band] keeps the extremes of a band, [lineSegments] splits a line at its gaps ([band] and [seriesSegments] do too). Points with
 * a NaN or infinite value are skipped everywhere. No Android types.
 */
object Downsample {
    /** A gap is longer than this many median steps. */
    const val GAP_FACTOR = 3

    /** [t] and [v] without the points whose value is not finite; the same arrays when all are finite. */
    @JvmStatic
    fun clean(t: LongArray, v: DoubleArray): Points {
        val n = minOf(t.size, v.size)
        var bad = t.size != v.size
        if (!bad) for (i in 0 until n) if (!v[i].isFinite()) { bad = true; break }
        if (!bad) return Points(t, v)
        val ot = LongArray(n)
        val ov = DoubleArray(n)
        var k = 0
        for (i in 0 until n) {
            if (!v[i].isFinite()) continue
            ot[k] = t[i]
            ov[k] = v[i]
            k++
        }
        return Points(ot.copyOf(k), ov.copyOf(k))
    }

    /**
     * Largest triangle three buckets: [threshold] points (at least 3) of the line, the first and the last among them, the
     * time ascending. [threshold] or fewer points are returned as they are (after dropping the non-finite ones).
     */
    @JvmStatic
    fun lttb(t: LongArray, v: DoubleArray, threshold: Int): Points {
        val p = clean(t, v)
        val n = p.size
        val limit = threshold.coerceAtLeast(3)
        if (n <= limit) return p
        val x = DoubleArray(n) { (p.t[it] - p.t[0]).toDouble() } // relative times: the doubles stay exact
        val buckets = limit - 2
        val pick = IntArray(limit)
        pick[0] = 0
        var a = 0
        for (i in 0 until buckets) {
            val start = bucketStart(i, n, buckets)
            val end = bucketStart(i + 1, n, buckets)
            val nextEnd = if (i + 1 < buckets) bucketStart(i + 2, n, buckets) else n
            var avgX = 0.0
            var avgY = 0.0
            for (j in end until nextEnd) {
                avgX += x[j]
                avgY += p.v[j]
            }
            avgX /= (nextEnd - end)
            avgY /= (nextEnd - end)
            var best = start
            var bestArea = -1.0
            for (j in start until end) {
                val area = Math.abs((x[a] - avgX) * (p.v[j] - p.v[a]) - (x[a] - x[j]) * (avgY - p.v[a]))
                if (area > bestArea) {
                    bestArea = area
                    best = j
                }
            }
            pick[i + 1] = best
            a = best
        }
        pick[limit - 1] = n - 1
        return Points(LongArray(limit) { p.t[pick[it]] }, DoubleArray(limit) { p.v[pick[it]] })
    }

    /** The first index of bucket [i] of the [buckets] that split the points 1..n-2 (bucket [buckets] starts at n-1). */
    private fun bucketStart(i: Int, n: Int, buckets: Int): Int = 1 + ((i.toLong() * (n - 2)) / buckets).toInt()

    /**
     * A band reduced to about [threshold] points, one [BandPoints] per run of [segments] (a gap of the raw data stays a gap;
     * gaps are looked for before reducing, as in [lineSegments]). Each run gets a share of [threshold] by its size, at least 3
     * points, and is reduced by [bandRun]. Points with a non-finite [v] are skipped; a NaN [lo] or [hi] counts as the value.
     * Empty list for no points.
     */
    @JvmStatic
    fun band(t: LongArray, v: DoubleArray, lo: DoubleArray, hi: DoubleArray, threshold: Int): List<BandPoints> {
        val c = cleanBand(t, v, lo, hi)
        val tt = c.t
        val tv = c.v
        val tl = c.lo
        val th = c.hi
        val k = tt.size
        return segments(tt).map { r ->
            val share = shareOf(threshold, r.count(), k)
            bandRun(
                tt.copyOfRange(r.first, r.last + 1), tv.copyOfRange(r.first, r.last + 1),
                tl.copyOfRange(r.first, r.last + 1), th.copyOfRange(r.first, r.last + 1), share
            )
        }
    }

    /** The points of a band without the ones whose value is not finite; a NaN [lo] or [hi] becomes the value, and [lo]/[hi] are widened to hold it. */
    private fun cleanBand(t: LongArray, v: DoubleArray, lo: DoubleArray, hi: DoubleArray): BandPoints {
        val n0 = minOf(t.size, v.size, lo.size, hi.size)
        var k = 0
        val ct = LongArray(n0)
        val cv = DoubleArray(n0)
        val cl = DoubleArray(n0)
        val ch = DoubleArray(n0)
        for (i in 0 until n0) {
            if (!v[i].isFinite()) continue
            ct[k] = t[i]
            cv[k] = v[i]
            cl[k] = if (lo[i].isFinite()) minOf(lo[i], v[i]) else v[i]
            ch[k] = if (hi[i].isFinite()) maxOf(hi[i], v[i]) else v[i]
            k++
        }
        return BandPoints(ct.copyOf(k), cv.copyOf(k), cl.copyOf(k), ch.copyOf(k))
    }

    /** The share of [threshold] for a run of [count] of [total] points: by size, at least 3. */
    @JvmStatic
    fun shareOf(threshold: Int, count: Int, total: Int): Int =
        maxOf(3L, Math.round(threshold.toDouble() * count / total)).toInt()

    /**
     * One run (clean, no gap) reduced to [threshold] points (at least 3): the first and the last point as they are, the
     * points between in equal buckets of one point each: the mean time, the mean value, the lowest [lo] and the highest [hi]
     * of the bucket, so the extremes of the band stay. [threshold] or fewer points are returned as they are.
     */
    private fun bandRun(ct: LongArray, cv: DoubleArray, cl: DoubleArray, ch: DoubleArray, threshold: Int): BandPoints {
        val n = ct.size
        val limit = threshold.coerceAtLeast(3)
        if (n <= limit) return BandPoints(ct, cv, cl, ch)
        val buckets = limit - 2
        val ot = LongArray(limit)
        val ov = DoubleArray(limit)
        val ol = DoubleArray(limit)
        val oh = DoubleArray(limit)
        ot[0] = ct[0]; ov[0] = cv[0]; ol[0] = cl[0]; oh[0] = ch[0]
        for (i in 0 until buckets) {
            val s = bucketStart(i, n, buckets)
            val e = bucketStart(i + 1, n, buckets)
            var dt = 0.0
            var sum = 0.0
            var mn = Double.POSITIVE_INFINITY
            var mx = Double.NEGATIVE_INFINITY
            for (j in s until e) {
                dt += (ct[j] - ct[s]).toDouble()
                sum += cv[j]
                mn = minOf(mn, cl[j])
                mx = maxOf(mx, ch[j])
            }
            val c = e - s
            ot[i + 1] = ct[s] + Math.round(dt / c)
            ov[i + 1] = sum / c
            ol[i + 1] = mn
            oh[i + 1] = mx
        }
        ot[limit - 1] = ct[n - 1]; ov[limit - 1] = cv[n - 1]; ol[limit - 1] = cl[n - 1]; oh[limit - 1] = ch[n - 1]
        return BandPoints(ot, ov, ol, oh)
    }

    /** The median of the positive steps between neighbouring times of [t]; 0 when there are none. */
    @JvmStatic
    fun medianStep(t: LongArray): Long {
        var m = 0
        val d = LongArray(maxOf(t.size - 1, 0))
        for (i in 1 until t.size) {
            val s = t[i] - t[i - 1]
            if (s > 0) d[m++] = s
        }
        if (m == 0) return 0L
        d.sort(0, m)
        return d[m / 2]
    }

    /**
     * The runs of [t] that have no gap inside, as index ranges: a step longer than [factor] times the median step starts
     * a new run. One run for [t] with fewer than 3 points or without a positive step. Empty for no points.
     */
    @JvmStatic
    @JvmOverloads
    fun segments(t: LongArray, factor: Int = GAP_FACTOR): List<IntRange> = segments(t, medianStep(t), factor)

    /** [segments] with a given [median] step (of the full series, so a window of it finds the same gaps). */
    @JvmStatic
    @JvmOverloads
    fun segments(t: LongArray, median: Long, factor: Int = GAP_FACTOR): List<IntRange> {
        if (t.isEmpty()) return emptyList()
        if (t.size < 3 || median <= 0L) return listOf(0 until t.size)
        val limit = median * factor
        val out = ArrayList<IntRange>()
        var start = 0
        for (i in 1 until t.size) {
            if (t[i] - t[i - 1] > limit) {
                out.add(start until i)
                start = i
            }
        }
        out.add(start until t.size)
        return out
    }

    /**
     * [lttb] per run of [segments]: the gaps of the raw data stay gaps (a reduced line has wider steps, so gaps are looked
     * for before reducing). Each run gets a share of [threshold] by its size, at least 3 points; so the total can be a few
     * above [threshold] for a series with many runs.
     */
    @JvmStatic
    fun lineSegments(t: LongArray, v: DoubleArray, threshold: Int): List<Points> {
        val p = clean(t, v)
        val runs = segments(p.t)
        return runs.map { r ->
            val share = maxOf(3L, Math.round(threshold.toDouble() * r.count() / p.size)).toInt()
            lttb(p.t.copyOfRange(r.first, r.last + 1), p.v.copyOfRange(r.first, r.last + 1), share)
        }
    }

    /**
     * [s] reduced to about [threshold] points into ONE series: [band] merged for a series with a band, [lttb] for a line.
     * Gaps are lost (the points around a gap are joined); use [seriesSegments] to keep them. The same series when it is
     * small enough.
     */
    @JvmStatic
    fun series(s: ChartSeries, threshold: Int): ChartSeries {
        if (s.size <= threshold.coerceAtLeast(3) && s.v.all { it.isFinite() }) return s
        if (s.lo != null && s.hi != null) {
            return mergedBand(s, threshold)
        }
        val p = lttb(s.t, s.v, threshold)
        return s.withPoints(p.t, p.v)
    }

    private fun mergedBand(s: ChartSeries, threshold: Int): ChartSeries {
        val parts = band(s.t, s.v, s.lo!!, s.hi!!, Int.MAX_VALUE)
        val n = parts.sumOf { it.size }
        val t = LongArray(n); val v = DoubleArray(n); val l = DoubleArray(n); val h = DoubleArray(n)
        var k = 0
        for (b in parts) {
            b.t.copyInto(t, k); b.v.copyInto(v, k); b.lo.copyInto(l, k); b.hi.copyInto(h, k)
            k += b.size
        }
        return reducedBand(s, BandPoints(t, v, l, h), threshold)
    }

    /** One run of [s] as a band, reduced with the bucket math of [bandRun]. */
    private fun reducedBand(s: ChartSeries, b: BandPoints, threshold: Int): ChartSeries {
        val r = bandRun(b.t, b.v, b.lo, b.hi, threshold)
        return s.withPoints(r.t, r.v, r.lo, r.hi)
    }

    /**
     * One run of a series (no gap inside, decided by the caller, for instance from the median step of the full series)
     * reduced to about [threshold] points: [lttb] for a line, the bucket math of [band] for a series with a band. The
     * non-finite points are dropped. The same series when it is small enough and finite.
     */
    @JvmStatic
    fun run(s: ChartSeries, threshold: Int): ChartSeries {
        if (s.size <= threshold.coerceAtLeast(3) && s.v.all { it.isFinite() }) return s
        val lo = s.lo
        val hi = s.hi
        if (lo != null && hi != null) {
            val c = cleanBand(s.t, s.v, lo, hi)
            val r = bandRun(c.t, c.v, c.lo, c.hi, threshold)
            return s.withPoints(r.t, r.v, r.lo, r.hi)
        }
        val p = lttb(s.t, s.v, threshold)
        return s.withPoints(p.t, p.v)
    }

    /**
     * [s] reduced to about [threshold] points as one series per run of [segments]: a gap of the raw data stays a gap. Each
     * run is reduced with [lttb] (or [band] for a series with a band) and keeps the id, unit, style, axis and total of [s].
     * Each run gets a share of [threshold] by its size, at least 3 points. A series without a gap that is small enough and
     * finite comes back as it is, in a list of one. Empty list for no points.
     */
    @JvmStatic
    fun seriesSegments(s: ChartSeries, threshold: Int): List<ChartSeries> {
        val lo = s.lo
        val hi = s.hi
        if (lo != null && hi != null) {
            val parts = band(s.t, s.v, lo, hi, threshold)
            if (parts.size == 1 && s.size <= threshold.coerceAtLeast(3) && s.v.all { it.isFinite() }) return listOf(s)
            return parts.map { s.withPoints(it.t, it.v, it.lo, it.hi) }
        }
        val parts = lineSegments(s.t, s.v, threshold)
        if (parts.size == 1 && s.size <= threshold.coerceAtLeast(3) && s.v.all { it.isFinite() }) return listOf(s)
        return parts.map { s.withPoints(it.t, it.v) }
    }
}
