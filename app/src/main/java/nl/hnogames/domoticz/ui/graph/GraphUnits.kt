package nl.hnogames.domoticz.ui.graph

import org.json.JSONObject

/**
 * Fills the blank units of graph series from the device JSON, before [AxisAssign] runs (it groups series by unit): the
 * unit suffix of Usage ("432 Watt"), CounterToday and Counter ("1.234 kWh"), else ValueUnits; a counter that tells
 * nothing keeps the legacy "kWh"; the speed of a wind sensor gets the server's wind unit ([windSign]), else "m/s". A unit the mapper already knows is never replaced. No Android types.
 */
object GraphUnits {
    const val LEGACY_COUNTER_UNIT = "kWh"
    const val DEFAULT_WIND_UNIT = "m/s"
    private val NUMBER = Regex("""^\s*[-+]?[\d.,]+(?:[eE][-+]?\d+)?\s*""")

    /** The text after the leading number of [text] ("432 Watt" gives "Watt"); "" for none or a text without a number. */
    @JvmStatic
    fun suffix(text: String?): String {
        val s = text?.trim().orEmpty()
        val m = NUMBER.find(s) ?: return ""
        return s.substring(m.range.last + 1).trim()
    }

    @JvmStatic
    @JvmOverloads
    fun fill(series: List<ChartSeries>, sensor: String, json: JSONObject?, windSign: String? = null): List<ChartSeries> {
        if (series.none { it.unit.isEmpty() }) return series
        fun text(name: String) = if (json == null || json.isNull(name)) "" else json.optString(name, "")
        val usage = suffix(text("Usage"))
        val today = suffix(text("CounterToday"))
        val counter = suffix(text("Counter"))
        val valueUnits = text("ValueUnits").trim()
        val legacy = if (sensor == "counter") LEGACY_COUNTER_UNIT else ""
        val wind = if (sensor.equals("wind", ignoreCase = true)) windSign?.trim().orEmpty().ifEmpty { DEFAULT_WIND_UNIT } else ""
        fun first(vararg c: String) = c.firstOrNull { it.isNotEmpty() }.orEmpty()
        return series.map { s ->
            if (s.unit.isNotEmpty()) s
            else {
                val unit = when (s.id) {
                    SeriesMapper.COUNTER -> first(counter, today, valueUnits, legacy)
                    SeriesMapper.USAGE, SeriesMapper.DELIVERY -> first(usage, today, counter, valueUnits, legacy)
                    SeriesMapper.VALUE, SeriesMapper.VALUE2 -> first(today, counter, valueUnits, usage, legacy)
                    SeriesMapper.SPEED -> first(valueUnits, wind)
                    else -> valueUnits
                }
                if (unit.isEmpty()) s else s.withUnit(unit)
            }
        }
    }
}
