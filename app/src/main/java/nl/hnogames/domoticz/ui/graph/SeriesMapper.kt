package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphFieldChoice
import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.device.spark.RawPoint

/**
 * Graph rows to [ChartSeries], the port of Graph.generateData without its float x and Float values. Every field a row
 * has becomes a series, as Graph.java does, whatever the sensor; [sensor] only decides units and the total policy.
 * Outside the day range a zero is missing data (as isValidGraphValue); temperature and setpoint keep their zeros.
 * Series without a single point are left out. No Android types.
 */
object SeriesMapper {
    const val TEMP = "temp"
    const val SETPOINT = "setpoint"
    const val HUMIDITY = "humidity"
    const val BAROMETER = "barometer"
    const val VALUE = "value"
    const val VALUE2 = "value2"
    const val USAGE = "usage"
    const val DELIVERY = "delivery"
    const val COUNTER = "counter"
    const val SPEED = "speed"
    const val DIRECTION = "direction"
    const val UV = "uv"
    const val U = "u"
    const val RAIN = "rain"
    const val CO2 = "co2"
    const val LUX = "lux"

    /** Every series id [map] can give, in the order [map] gives them: what a compare view lists as its metrics. */
    @JvmField
    val IDS: List<String> = listOf(TEMP, SETPOINT, HUMIDITY, BAROMETER, COUNTER, USAGE, DELIVERY, VALUE, VALUE2, DIRECTION, UV, SPEED, U, RAIN, CO2, LUX)

    private class Row(val t: Long, val f: Map<String, String?>, val day: Boolean)

    private class Spec(
        val id: String,
        val unit: String,
        val style: SeriesStyle,
        val hint: AxisHint = AxisHint.LEFT,
        val total: TotalPolicy = TotalPolicy.NONE,
        val value: (Row) -> Double?,
        val band: ((Row) -> Pair<Double, Double>?)? = null
    )

    /** The series of [rows] (one graph response) for [sensor] ("temp", "counter", ...) in [range]; [tempSign] is "C" or "F". */
    @JvmStatic
    @JvmOverloads
    fun map(rows: List<RawPoint>, sensor: String, range: GraphRange, tempSign: String? = null): List<ChartSeries> {
        val day = range == GraphRange.DAY
        val parsed = ArrayList<Row>(rows.size)
        for (r in rows) {
            val t = GraphMath.parseDate(r.date) ?: continue
            parsed.add(Row(t, r.fields, day))
        }
        parsed.sortBy { it.t } // stable
        val specs = specs(sensor, range, tempSign, parsed)
        val out = ArrayList<ChartSeries>(specs.size)
        for (s in specs) build(s, parsed)?.let { out.add(it) }
        return out
    }

    private fun build(s: Spec, rows: List<Row>): ChartSeries? {
        val t = LongArray(rows.size)
        val v = DoubleArray(rows.size)
        val lo = DoubleArray(rows.size)
        val hi = DoubleArray(rows.size)
        var n = 0
        var anyBand = false
        for (r in rows) {
            val x = s.value(r) ?: continue
            t[n] = r.t
            v[n] = x
            val b = s.band?.invoke(r)
            if (b != null) {
                lo[n] = b.first
                hi[n] = b.second
                anyBand = true
            } else {
                lo[n] = x
                hi[n] = x
            }
            n++
        }
        if (n == 0) return null
        return ChartSeries(
            s.id, s.unit, s.hint, s.style, t.copyOf(n), v.copyOf(n),
            if (anyBand) lo.copyOf(n) else null, if (anyBand) hi.copyOf(n) else null, s.total
        )
    }

    private fun specs(sensor: String, range: GraphRange, tempSign: String?, rows: List<Row>): List<Spec> {
        val long = range != GraphRange.DAY
        val tempUnit = GraphMath.unit("temp", tempSign)
        val counter = sensor == "counter"
        val sumPolicy = if (counter) TotalPolicy.LONG_RANGES else TotalPolicy.NONE
        val hasTemp = rows.any { temperatureOf(it) != null }
        val side = if (hasTemp) AxisHint.RIGHT else AxisHint.LEFT
        val hasV = rows.any { usageOf(it) != null }
        val hasEu = rows.any { valid(it, "eu") != null }
        val hasC = rows.any { valid(it, "c") != null }
        val counterRight = GraphFieldChoice.counterOnRightAxis(range.param, hasC, hasV, hasEu)
        return listOf(
            Spec(TEMP, tempUnit, SeriesStyle.AREA, value = { temperatureOf(it) }, band = { r ->
                if (r.f.containsKey("ta")) pair(num(r.f["tm"]), num(r.f["te"])) else null
            }),
            Spec(SETPOINT, tempUnit, SeriesStyle.LINE, value = { num(it.f["se"]) }),
            Spec(HUMIDITY, GraphMath.unit("temp", tempSign, "hu"), SeriesStyle.AREA, side, value = { valid(it, "hu") }),
            Spec(BAROMETER, GraphMath.unit("temp", tempSign, "ba"), SeriesStyle.LINE, side, value = { valid(it, "ba") }),
            Spec(COUNTER, "", SeriesStyle.STEP, if (counterRight) AxisHint.RIGHT else AxisHint.LEFT, value = { valid(it, "c") }),
            Spec(USAGE, "", SeriesStyle.LINE, total = sumPolicy, value = { valid(it, "eu") }),
            Spec(DELIVERY, "", SeriesStyle.LINE, total = sumPolicy, value = { totalOfField(it, "eg", "r1", "r2") }),
            Spec(VALUE, if (sensor == "Percentage") GraphMath.unit("Percentage", null) else "", SeriesStyle.AREA, total = sumPolicy,
                value = { usageOf(it) }, band = { r ->
                    // only a v_avg row has a band, and only when its value is not zero; a zero minimum is a real minimum
                    if (!r.f.containsKey("v") && r.f.containsKey("v_avg") && usageOf(r) != null) pair(num(r.f["v_min"]), num(r.f["v_max"])) else null
                }),
            Spec(VALUE2, "", SeriesStyle.LINE, total = sumPolicy, value = { r ->
                if (GraphFieldChoice.plotsSecondValue(range.param, r.f["v"], r.f["v1"], r.f["v2"])) valid(r, "v2") else null
            }),
            Spec(DIRECTION, "°", SeriesStyle.LINE, value = { valid(it, "di") }),
            Spec(UV, "", SeriesStyle.AREA, value = { valid(it, "uvi") }),
            Spec(SPEED, "", SeriesStyle.LINE, value = { valid(it, "sp") }),
            Spec(U, "", SeriesStyle.STEP, value = { r -> valid(r, "u") ?: valid(r, "u_max") }),
            Spec(RAIN, GraphMath.unit("rain", null), SeriesStyle.STEP, total = TotalPolicy.ALWAYS, value = { valid(it, "mm") }),
            Spec(CO2, "ppm", SeriesStyle.AREA, value = { r -> firstValid(r, "co2", "co2_avg") }, band = { r ->
                if (long) pair(num(r.f["co2_min"]), num(r.f["co2_max"])) else null
            }),
            Spec(LUX, GraphMath.unit("counter", null, "lux"), SeriesStyle.AREA, value = { r -> firstValid(r, "lux", "lux_avg") }, band = { r ->
                pair(num(r.f["lux_min"]), num(r.f["lux_max"]))
            })
        )
    }

    private fun pair(lo: Double?, hi: Double?): Pair<Double, Double>? =
        if (lo != null && hi != null && lo <= hi) lo to hi else null

    /** The number in [s], null when it is blank, not a number or not finite. */
    private fun num(s: String?): Double? {
        val d = s?.trim()?.toDoubleOrNull() ?: return null
        return if (d.isNaN() || d.isInfinite()) null else d
    }

    /** As Graph.isValidGraphValue: a number, and outside the day range not a zero. */
    private fun valid(r: Row, field: String): Double? {
        val d = num(r.f[field]) ?: return null
        return if (!r.day && d == 0.0) null else d
    }

    private fun firstValid(r: Row, a: String, b: String): Double? {
        val x = r.f[a]?.trim()
        return if (!x.isNullOrEmpty()) valid(r, a) else valid(r, b)
    }

    private fun temperatureOf(r: Row): Double? = if (r.f.containsKey("ta")) num(r.f["ta"]) else num(r.f["te"])

    /** "v" (a row without "v" has "v_avg" in the longer ranges), else the sum of the tariffs; see [GraphFieldChoice.usage]. */
    private fun usageOf(r: Row): Double? {
        val whole = if (r.f.containsKey("v")) r.f["v"] else r.f["v_avg"]
        return totalOf(r, whole, "v1", "v2")
    }

    private fun totalOfField(r: Row, wholeField: String, a: String, b: String): Double? = totalOf(r, r.f[wholeField], a, b)

    private fun totalOf(r: Row, whole: String?, a: String, b: String): Double? {
        val w = whole?.trim()?.takeIf { it.isNotEmpty() }
        val value = when {
            w != null -> num(w)
            r.day -> null
            else -> {
                val x = num(r.f[a])
                val y = num(r.f[b])
                if (x == null && y == null) null else (x ?: 0.0) + (y ?: 0.0)
            }
        }
        return if (value == null || (!r.day && value == 0.0)) null else value
    }
}
