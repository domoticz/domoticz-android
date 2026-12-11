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

/** The pure part of the graph section: rows to points, statistics and axis labels. No Android types. */
object GraphMath {
    /** The value fields to try for [sensor] in [range], most specific first: the first list that gives any point is used. */
    @JvmStatic
    fun valueFields(sensor: String, range: GraphRange): List<List<String>> = when (sensor) {
        "temp" -> {
            val primary = listOf(range.tempFields.value)
            listOf(primary, SparkMath.fieldsFor("temp").filter { it !in primary })
        }
        "Percentage" -> listOf(listOf("v", "v_avg"))
        else -> listOf(SparkMath.fieldsFor(sensor))
    }

    /** The (min, max) fields of the band of [sensor] in [range]; null when it has none. */
    @JvmStatic
    fun bandFields(sensor: String, range: GraphRange): Pair<String, String>? = when {
        sensor == "temp" -> range.tempFields.let { f -> if (f.min != null && f.max != null) f.min to f.max else null }
        sensor == "Percentage" && range != GraphRange.DAY -> "v_min" to "v_max"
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
    fun points(rows: List<RawPoint>, sensor: String, range: GraphRange): List<GraphPoint> {
        val band = bandFields(sensor, range)
        for (fields in valueFields(sensor, range)) {
            if (fields.isEmpty()) continue
            val out = ArrayList<GraphPoint>(rows.size)
            for (row in rows) {
                val t = parseDate(row.date) ?: continue
                val v = fields.firstNotNullOfOrNull { number(row.fields[it]) } ?: continue
                val lo = band?.let { number(row.fields[it.first]) }
                val hi = band?.let { number(row.fields[it.second]) }
                if (lo != null && hi != null && lo <= hi) out.add(GraphPoint(t, v, lo, hi)) else out.add(GraphPoint(t, v))
            }
            if (out.isNotEmpty()) return out.sortedBy { it.t }
        }
        return emptyList()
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

    /** The unit of the values of [sensor]: "°C" for a temperature ([tempSign] "C" or "F"), "%" for a percentage, "mm" for rain, none otherwise. */
    @JvmStatic
    fun unit(sensor: String?, tempSign: String?): String = when (sensor) {
        "temp" -> "°" + tempSign.orEmpty().ifEmpty { "C" }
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

    /** The label of a time axis end: the clock for a day, the date for the longer ranges. [t] is server time read as UTC. */
    @JvmStatic
    fun timeLabel(t: Long, range: GraphRange, locale: Locale): String {
        val pattern = when (range) {
            GraphRange.DAY -> "HH:mm"
            GraphRange.WEEK, GraphRange.MONTH -> "d MMM"
            GraphRange.YEAR -> "MMM yyyy"
        }
        return SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(java.util.Date(t))
    }

    /** The extras GraphActivity reads for [request]; [title] is shown in its toolbar. */
    @JvmStatic
    fun launchExtras(request: GraphRequest, title: String): Map<String, Any> = mapOf(
        "IDX" to request.idx,
        "RANGE" to request.range,
        "TYPE" to request.type,
        "TITLE" to title.uppercase(Locale.getDefault()),
        // as the Temperature page asks for a temperature graph; the other pages use 1
        "STEPS" to if (request.type == "temp") 3 else 1
    )
}
