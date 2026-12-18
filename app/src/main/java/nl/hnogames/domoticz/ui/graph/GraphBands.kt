package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.range.RangeStop

/** The colour range bands of a graph: which series the ranges of a device belong to, and on which axis. No Android types. */
object GraphBands {
    /** The series id of a RangeBars key (temp, hum, baro, speed, rain, uvi); null for another key (data, none). */
    @JvmStatic
    fun seriesFor(barKey: String?): String? = when (barKey) {
        "temp" -> SeriesMapper.TEMP
        "hum" -> SeriesMapper.HUMIDITY
        "baro" -> SeriesMapper.BAROMETER
        "speed" -> SeriesMapper.SPEED
        "rain" -> SeriesMapper.RAIN
        "uvi" -> SeriesMapper.UV
        else -> null
    }

    /**
     * The bands of [stops] for the bar [barKey], on the side the mapped series has in [assignment]; a key that maps to no series
     * ("data", a flat array) uses the first series. Null without stops, without that series, or when it is hidden or has no axis.
     */
    @JvmStatic
    fun of(stops: List<RangeStop>, barKey: String?, series: List<ChartSeries>, visible: Set<String>, assignment: AxisAssignment): ChartRangeBands? {
        if (stops.isEmpty()) return null
        val wanted = seriesFor(barKey)
        val target = (if (wanted == null) series.firstOrNull() else series.firstOrNull { it.id == wanted }) ?: return null
        if (target.id !in visible) return null
        val side = assignment.sides[target.id] ?: return null
        if (side == AxisSide.DISABLED) return null
        return ChartRangeBands(stops, side)
    }
}
