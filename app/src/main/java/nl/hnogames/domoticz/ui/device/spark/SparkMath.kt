package nl.hnogames.domoticz.ui.device.spark

import java.util.Locale

/** One row of a graph response: the "d" date text and the raw string value of every field the row has. */
data class RawPoint(val date: String?, val fields: Map<String, String?>)

/** A parsed point: the server local time as epoch millis (read as if it were UTC, so only differences count) and the value. */
data class SparkPoint(val t: Long, val v: Float)

enum class Trend { UP, DOWN, FLAT }

/** The pure part of the sparkline: parsing the graph rows, bucketing and the trend. No Android types. */
object SparkMath {
    const val BUCKETS = 48
    const val BUCKET_MS = 30 * 60 * 1000L
    const val LIVE_MIN_GAP_MS = 5 * 60 * 1000L

    /** Relative size of the dead band of [trend]: a change under this share of the range is flat. */
    const val DEAD_BAND = 0.05f

    /** The value fields to try per graph sensor string, in order (the first one a row has is used). */
    fun fieldsFor(sensor: String): List<String> = when (sensor) {
        "temp" -> listOf("te", "hu", "ba", "se")
        "counter" -> listOf("v", "eu", "u", "c", "lux", "co2")
        "Percentage" -> listOf("v")
        "rain" -> listOf("mm")
        "wind" -> listOf("sp")
        "uv" -> listOf("uvi")
        else -> emptyList()
    }

    /** Rows to points, oldest first. A row without a date or a usable number is skipped. */
    fun parse(points: List<RawPoint>, sensor: String): List<SparkPoint> {
        val fields = fieldsFor(sensor)
        if (fields.isEmpty()) return emptyList()
        val out = ArrayList<SparkPoint>(points.size)
        for (p in points) {
            val t = parseDate(p.date) ?: continue
            val v = fields.firstNotNullOfOrNull { f -> number(p.fields[f]) } ?: continue
            out.add(SparkPoint(t, v))
        }
        out.sortBy { it.t }
        return out
    }

    private fun number(s: String?): Float? {
        val f = s?.trim()?.toFloatOrNull() ?: return null
        return if (f.isNaN() || f.isInfinite()) null else f
    }

    /** "yyyy-MM-dd HH:mm" as minutes since the epoch, in millis; null when the text is not of that shape. */
    fun parseDate(d: String?): Long? {
        if (d == null || d.length < 16) return null
        val y = d.substring(0, 4).toIntOrNull() ?: return null
        val mo = d.substring(5, 7).toIntOrNull() ?: return null
        val da = d.substring(8, 10).toIntOrNull() ?: return null
        val h = d.substring(11, 13).toIntOrNull() ?: return null
        val mi = d.substring(14, 16).toIntOrNull() ?: return null
        if (d[4] != '-' || d[7] != '-' || mo !in 1..12 || da !in 1..31 || h !in 0..23 || mi !in 0..59) return null
        return (daysFromCivil(y, mo, da) * 24L * 60 + h * 60 + mi) * 60_000L
    }

    // days since 1970-01-01 (Howard Hinnant's algorithm)
    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    /**
     * At most [BUCKETS] buckets of [BUCKET_MS], counted back from the newest point (not from the phone clock, the
     * server clock may differ). Each bucket is the average of its points; a bucket without points is skipped.
     * The point time is the mean time of the bucket's points.
     */
    fun downsample(series: List<SparkPoint>): List<SparkPoint> {
        if (series.isEmpty()) return emptyList()
        val newest = series.maxOf { it.t }
        val sums = DoubleArray(BUCKETS)
        val times = DoubleArray(BUCKETS)
        val counts = IntArray(BUCKETS)
        for (p in series) {
            val back = ((newest - p.t) / BUCKET_MS).toInt()
            if (back < 0 || back >= BUCKETS) continue
            val i = BUCKETS - 1 - back
            sums[i] += p.v.toDouble()
            times[i] += p.t.toDouble()
            counts[i]++
        }
        val out = ArrayList<SparkPoint>()
        for (i in 0 until BUCKETS) {
            if (counts[i] == 0) continue
            out.add(SparkPoint((times[i] / counts[i]).toLong(), (sums[i] / counts[i]).toFloat()))
        }
        return out
    }

    /**
     * The direction of the last hour: [lastHour] are its points, oldest first. The slope between the first and
     * the last of them is flat when it is within [DEAD_BAND] of the value range of the whole series (or of
     * the value itself when the series is constant).
     */
    fun trend(lastHour: List<SparkPoint>, whole: List<SparkPoint> = lastHour): Trend {
        if (lastHour.size < 2) return Trend.FLAT
        val delta = lastHour.last().v - lastHour.first().v
        val lo = whole.minOf { it.v }
        val hi = whole.maxOf { it.v }
        val band = maxOf((hi - lo) * DEAD_BAND, 0.01f)
        return when {
            delta > band -> Trend.UP
            delta < -band -> Trend.DOWN
            else -> Trend.FLAT
        }
    }

    /** The trend of [series] over its last hour. */
    fun trendOf(series: List<SparkPoint>): Trend {
        if (series.size < 2) return Trend.FLAT
        val newest = series.last().t
        return trend(series.filter { newest - it.t <= 60 * 60_000L }, series)
    }

    /**
     * Adds the live [value] at [nowMs], which must be on the scale of the series (the last point plus the age of the data, since the server clock is not the phone clock) when the
     * last point is at least [LIVE_MIN_GAP_MS] older; otherwise the series is returned as it is.
     */
    fun appendLive(series: List<SparkPoint>, value: Float, nowMs: Long): List<SparkPoint> {
        if (value.isNaN() || value.isInfinite() || series.isEmpty()) return series
        if (nowMs - series.last().t < LIVE_MIN_GAP_MS) return series
        return series + SparkPoint(nowMs, value)
    }

    /** [series] without points whose value is NaN or infinite (a bad value would poison the range of the drawing). */
    fun finite(series: List<SparkPoint>): List<SparkPoint> =
        if (series.all { it.v.isFinite() }) series else series.filter { it.v.isFinite() }

    /**
     * The value range to draw [series] in as (low, high): the min and max, or the value minus and plus 1 when all values
     * are equal, so a flat series is drawn in the middle. Null for an empty series. Expects finite values, see [finite].
     */
    fun bounds(series: List<SparkPoint>): Pair<Float, Float>? {
        if (series.isEmpty()) return null
        var lo = series[0].v
        var hi = lo
        for (p in series) {
            if (p.v < lo) lo = p.v
            if (p.v > hi) hi = p.v
        }
        return if (hi - lo < 1e-6f) Pair(lo - 1f, hi + 1f) else Pair(lo, hi)
    }

    /** "18.2" style text of a value for the content description. */
    fun format(v: Float): String =
        if (v == Math.rint(v.toDouble()).toFloat() && Math.abs(v) < 1e6f) v.toInt().toString()
        else String.format(Locale.getDefault(), "%.1f", v)
}
