package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import org.json.JSONObject

/**
 * What a graph widget shows, saved as JSON in WidgetEntity.customValue: the spark [sensor] of the device and the [range].
 * [units] is the JSON text of the unit fields of the device row taken when the widget was set up (see [unitHints]): a graph
 * response carries no units, and the widget has no device row of its own to ask [nl.hnogames.domoticz.ui.graph.GraphUnits].
 */
data class GraphWidgetSpec(val sensor: String, val range: GraphRange, val units: String? = null) {
    fun toJson(): String {
        val o = JSONObject().put(KEY_SENSOR, sensor).put(KEY_RANGE, range.param)
        if (units != null) o.put(KEY_UNITS, JSONObject(units))
        return o.toString()
    }

    /** [units] as the device JSON [nl.hnogames.domoticz.ui.graph.GraphUnits.fill] reads; null for none. */
    fun unitsObject(): JSONObject? = units?.let { runCatching { JSONObject(it) }.getOrNull() }

    companion object {
        private const val KEY_SENSOR = "sensor"
        private const val KEY_RANGE = "range"
        private const val KEY_UNITS = "units"

        /** The device row fields the unit of a graph comes from. */
        private val UNIT_FIELDS = listOf("Usage", "CounterToday", "Counter", "ValueUnits")

        /** The widget ranges: the year is too long for a small widget. */
        private val WIDGET_RANGES = listOf(GraphRange.DAY, GraphRange.WEEK, GraphRange.MONTH)

        /** The ranges a graph widget offers for [sensor], in order: those the graph screen offers, minus the year. Empty for an unknown sensor. */
        @JvmStatic
        fun rangesFor(sensor: String?): List<GraphRange> = GraphRange.available(sensor).filter { it in WIDGET_RANGES }

        /** The unit fields of the device row [deviceJson] as JSON text; null for none (or a row that is not JSON). */
        @JvmStatic
        fun unitHints(deviceJson: String?): String? {
            if (deviceJson.isNullOrBlank()) return null
            return try {
                val row = JSONObject(deviceJson)
                val out = JSONObject()
                for (k in UNIT_FIELDS) if (!row.isNull(k)) row.optString(k, "").takeIf { it.isNotBlank() }?.let { out.put(k, it) }
                if (out.length() == 0) null else out.toString()
            } catch (e: Exception) {
                null
            }
        }

        /** The spec for a pick; null for a blank or unknown sensor. An unavailable range becomes [GraphRange.DAY]. */
        @JvmStatic
        @JvmOverloads
        fun of(sensor: String?, range: GraphRange?, units: String? = null): GraphWidgetSpec? {
            val s = sensor?.trim().orEmpty()
            if (s.isEmpty() || GraphRange.typeFor(s) == null) return null
            return GraphWidgetSpec(s, range?.takeIf { it in rangesFor(s) } ?: GraphRange.DAY, units)
        }

        /** Parses a saved custom value; null when it is not JSON or has no known sensor. An unknown or unavailable range is [GraphRange.DAY]. */
        @JvmStatic
        fun parse(customValue: String?): GraphWidgetSpec? {
            if (customValue.isNullOrBlank()) return null
            return try {
                val o = JSONObject(customValue)
                val sensor = if (o.isNull(KEY_SENSOR)) null else o.optString(KEY_SENSOR, "")
                val saved = if (o.isNull(KEY_RANGE)) null else o.optString(KEY_RANGE, "")
                of(sensor, GraphRange.entries.firstOrNull { it.param == saved }, o.optJSONObject(KEY_UNITS)?.toString())
            } catch (e: Exception) {
                null
            }
        }
    }
}
