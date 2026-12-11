package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.spark.RawPoint
import nl.hnogames.domoticz.ui.device.spark.SparkMath
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** One point of the detail graph: [t] as in [nl.hnogames.domoticz.ui.device.spark.SparkPoint], [v] the line, [lo] and [hi] the min/max band of the longer ranges. */
data class GraphPoint(val t: Long, val v: Float, val lo: Float? = null, val hi: Float? = null)

/** Lowest and highest value of a graph (the band included), the latest value, and whether the points carry a band. */
data class GraphStats(val min: Float, val max: Float, val last: Float, val hasBand: Boolean)

/** The points of one graph response and the row field that supplied them ([field] decides the unit of a "temp" graph). */
data class GraphSeries(val points: List<GraphPoint>, val field: String?)

/** The pure part of the graph section: rows to points, statistics and axis labels. No Android types. */
object GraphMath {
    /**
     * The value fields to try for [sensor] in [range], most specific first: the first list that gives any point is used.
     * A "temp" graph tries each field alone so the field that supplied the values is known (humidity and barometer
     * devices share the "temp" graph). The counter list is what Graph.java reads for a counter: "v" or "v_avg" (the
     * longer ranges), "eu", "u" or "u_max", "c", "lux" or "lux_avg" and "co2".
     */
    @JvmStatic
    fun valueFields(sensor: String, range: GraphRange): List<List<String>> = when (sensor) {
        "temp" -> {
            val primary = range.tempFields.value
            listOf(listOf(primary)) + SparkMath.fieldsFor("temp").filter { it != primary }.map { listOf(it) }
        }
        "Percentage" -> listOf(listOf("v", "v_avg"))
        "counter" -> listOf(COUNTER_FIELDS)
        else -> listOf(SparkMath.fieldsFor(sensor))
    }

    private val COUNTER_FIELDS = listOf("v", "v_avg", "eu", "u", "u_max", "c", "lux", "lux_avg", "co2")

    /** The (min, max) fields of the band of a row of [sensor] in [range] whose value came from [field]; null when it has none. */
    @JvmStatic
    fun bandFor(sensor: String, range: GraphRange, field: String): Pair<String, String>? = when (sensor) {
        "temp" -> range.tempFields.let { f -> if (field == f.value && f.min != null && f.max != null) f.min to f.max else null }
        "Percentage" -> if (range != GraphRange.DAY) "v_min" to "v_max" else null
        "counter" -> when (field) {
            "v_avg" -> "v_min" to "v_max"
            "lux_avg" -> "lux_min" to "lux_max"
            "co2" -> "co2_min" to "co2_max"
            else -> null
        }
        else -> null
    }

    /** "yyyy-MM-dd HH:mm" (day) or "yyyy-MM-dd" (the longer ranges) as in [SparkMath.parseDate]; null for anything else. */
    @JvmStatic
    fun parseDate(d: String?): Long? =
        if (d != null && d.length == 10) SparkMath.parseDate("$d 00:00") else SparkMath.parseDate(d)

    private fun number(s: String?): Float? {
        val f = s?.trim()?.toFloatOrNull() ?: return null
        return if (f.isNaN() || f.isInfinite()) null else f
    }

    /** The rows of one graph response as points, oldest first; a row without a date or a usable value is skipped. */
    @JvmStatic
    fun points(rows: List<RawPoint>, sensor: String, range: GraphRange): List<GraphPoint> = series(rows, sensor, range).points

    /** As [points], with the field that supplied the value of the last row. */
    @JvmStatic
    fun series(rows: List<RawPoint>, sensor: String, range: GraphRange): GraphSeries {
        for (fields in valueFields(sensor, range)) {
            if (fields.isEmpty()) continue
            val out = ArrayList<GraphPoint>(rows.size)
            var last: String? = null
            for (row in rows.sortedBy { parseDate(it.date) ?: Long.MAX_VALUE }) {
                val t = parseDate(row.date) ?: continue
                val f = fields.firstOrNull { number(row.fields[it]) != null } ?: continue
                val v = number(row.fields[f]) ?: continue
                last = f
                val band = bandFor(sensor, range, f)
                val lo = band?.let { number(row.fields[it.first]) }
                val hi = band?.let { number(row.fields[it.second]) }
                if (lo != null && hi != null && lo <= hi) out.add(GraphPoint(t, v, lo, hi)) else out.add(GraphPoint(t, v))
            }
            if (out.isNotEmpty()) return GraphSeries(out.sortedBy { it.t }, last)
        }
        return GraphSeries(emptyList(), null)
    }

    /** Min, max and last of [points]; null for none. */
    @JvmStatic
    fun stats(points: List<GraphPoint>): GraphStats? {
        if (points.isEmpty()) return null
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        var band = false
        for (p in points) {
            lo = minOf(lo, p.lo ?: p.v, p.v)
            hi = maxOf(hi, p.hi ?: p.v, p.v)
            if (p.lo != null && p.hi != null) band = true
        }
        return GraphStats(lo, hi, points.last().v, band)
    }

    /**
     * The unit of the values of [sensor]: "°C" for a temperature ([tempSign] "C" or "F"), "%" for a percentage, "mm" for
     * rain, none otherwise. A "temp" graph that [field] shows humidity ("hu") or barometer ("ba") in is "%" or "hPa".
     */
    @JvmStatic
    @JvmOverloads
    fun unit(sensor: String?, tempSign: String?, field: String? = null): String = when (sensor) {
        "temp" -> when (field) {
            "hu" -> "%"
            "ba" -> "hPa"
            else -> "°" + tempSign.orEmpty().ifEmpty { "C" }
        }
        "Percentage" -> "%"
        "rain" -> "mm"
        else -> ""
    }

    /** "21.5 °C" style text: a unit that is a sign ("°C", "%") sticks to the number, a word ("mm") is separated. */
    @JvmStatic
    fun valueLabel(v: Float, unit: String): String {
        val n = SparkMath.format(v)
        return when {
            unit.isEmpty() -> n
            unit.startsWith("%") || unit.startsWith("°") -> n + unit
            else -> "$n $unit"
        }
    }

    /** The [android.text.format.DateFormat.getBestDateTimePattern] skeleton of a time axis label of [range]. */
    @JvmStatic
    fun timeSkeleton(range: GraphRange, is24h: Boolean): String = when (range) {
        GraphRange.DAY -> if (is24h) "Hm" else "hm"
        GraphRange.WEEK, GraphRange.MONTH -> "dMMM"
        GraphRange.YEAR -> "MMMyyyy"
    }

    /** The label of a time axis end with the fixed patterns of [timeSkeleton] (the fallback of the [pattern] form). */
    @JvmStatic
    fun timeLabel(t: Long, range: GraphRange, locale: Locale): String = timeLabel(
        t, locale,
        when (range) {
            GraphRange.DAY -> "HH:mm"
            GraphRange.WEEK, GraphRange.MONTH -> "d MMM"
            GraphRange.YEAR -> "MMM yyyy"
        }
    )

    /** The label of a time axis end in [pattern] (from the best pattern of the locale). [t] is server time read as UTC. */
    @JvmStatic
    fun timeLabel(t: Long, locale: Locale, pattern: String): String =
        SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(java.util.Date(t))

    /** The extras GraphActivity reads for [request]; [title] is shown in its toolbar. */
    @JvmStatic
    fun launchExtras(request: GraphRequest, title: String): Map<String, Any> = mapOf(
        "IDX" to request.idx,
        "RANGE" to request.range,
        "TYPE" to request.type,
        "TITLE" to title.uppercase(Locale.getDefault())
    )
}
