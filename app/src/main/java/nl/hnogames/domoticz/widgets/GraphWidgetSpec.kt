package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import org.json.JSONObject

/** What a graph widget shows, saved as JSON in WidgetEntity.customValue: the spark [sensor] of the device and the [range]. */
data class GraphWidgetSpec(val sensor: String, val range: GraphRange) {
    fun toJson(): String = JSONObject().put(KEY_SENSOR, sensor).put(KEY_RANGE, range.param).toString()

    companion object {
        private const val KEY_SENSOR = "sensor"
        private const val KEY_RANGE = "range"

        /** The widget ranges: the year is too long for a small widget. */
        private val WIDGET_RANGES = listOf(GraphRange.DAY, GraphRange.WEEK, GraphRange.MONTH)

        /** The ranges a graph widget offers for [sensor], in order: those the graph screen offers, minus the year. Empty for an unknown sensor. */
        @JvmStatic
        fun rangesFor(sensor: String?): List<GraphRange> = GraphRange.available(sensor).filter { it in WIDGET_RANGES }

        /** The spec for a pick; null for a blank or unknown sensor. An unavailable range becomes [GraphRange.DAY]. */
        @JvmStatic
        fun of(sensor: String?, range: GraphRange?): GraphWidgetSpec? {
            val s = sensor?.trim().orEmpty()
            if (s.isEmpty() || GraphRange.typeFor(s) == null) return null
            return GraphWidgetSpec(s, range?.takeIf { it in rangesFor(s) } ?: GraphRange.DAY)
        }

        /** Parses a saved custom value; null when it is not JSON or has no known sensor. An unknown or unavailable range is [GraphRange.DAY]. */
        @JvmStatic
        fun parse(customValue: String?): GraphWidgetSpec? {
            if (customValue.isNullOrBlank()) return null
            return try {
                val o = JSONObject(customValue)
                val sensor = if (o.isNull(KEY_SENSOR)) null else o.optString(KEY_SENSOR, "")
                val saved = if (o.isNull(KEY_RANGE)) null else o.optString(KEY_RANGE, "")
                of(sensor, GraphRange.entries.firstOrNull { it.param == saved })
            } catch (e: Exception) {
                null
            }
        }
    }
}
