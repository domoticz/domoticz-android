package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.spark.SparkMath

/** What the graph screen is asked for: the extras RANGE and TYPE of GraphActivity, for device [idx]. */
data class GraphRequest(val idx: Int, val range: String, val type: String)

/** Value fields of a temperature graph row: [value] is the line, [min] and [max] the band of the longer ranges. */
data class TempFields(val value: String, val min: String?, val max: String?, val extras: List<String>)

/** The ranges of the graph section of the detail sheet. [param] is the value Domoticz and GraphActivity use. */
enum class GraphRange(val param: String) {
    DAY("day"), WEEK("week"), MONTH("month"), YEAR("year");

    /** Width of one bucket when a series of this range is reduced to a sparkline. */
    val bucketMs: Long
        get() = when (this) {
            DAY -> SparkMath.BUCKET_MS
            WEEK -> 4 * HOUR_MS
            MONTH -> DAY_MS
            YEAR -> 7 * DAY_MS
        }

    /**
     * The value fields of a temperature row of this range (ported from Graph.generateData): the day graph has "te"
     * per point; the longer ranges have "ta" (average) with "tm" and "te" as min and max. "se", "hu" and "ba" come with both.
     */
    val tempFields: TempFields
        get() = if (this == DAY) TempFields("te", null, null, EXTRA_TEMP_FIELDS)
        else TempFields("ta", "tm", "te", EXTRA_TEMP_FIELDS)

    companion object {
        private const val HOUR_MS = 60 * 60 * 1000L
        private const val DAY_MS = 24 * HOUR_MS
        private val EXTRA_TEMP_FIELDS = listOf("se", "hu", "ba")
        private val SENSORS = setOf("temp", "counter", "Percentage", "rain", "wind", "uv")
        private val WEEK_SENSORS = setOf("counter", "rain")

        /** The "type" extra for the graph of a spark sensor ("temp", "counter", ...); null for a sensor the graph screen does not know. */
        @JvmStatic
        fun typeFor(sensor: String?): String? = sensor?.takeIf { it in SENSORS }

        /** The ranges offered for [sensor], in order: week only for counter and rain, as Graph.java does; none for an unknown sensor. */
        @JvmStatic
        fun available(sensor: String?): List<GraphRange> = when {
            typeFor(sensor) == null -> emptyList()
            sensor in WEEK_SENSORS -> entries.toList()
            else -> listOf(DAY, MONTH, YEAR)
        }

        /** The saved range name when it is offered for [sensor], else [DAY]. */
        @JvmStatic
        fun resolve(saved: String?, sensor: String?): GraphRange =
            entries.firstOrNull { it.param == saved }?.takeIf { it in available(sensor) } ?: DAY

        /** The request for the graph screen; null without a spark key (or a sensor the screen does not know): then there is no graph. */
        @JvmStatic
        fun request(spark: SparkKey?, range: GraphRange): GraphRequest? {
            val key = spark ?: return null
            val type = typeFor(key.sensor) ?: return null
            if (range !in available(key.sensor)) return null
            return GraphRequest(key.idx, range.param, type)
        }
    }
}
