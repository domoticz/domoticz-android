package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.spark.RawPoint
import nl.hnogames.domoticz.ui.graph.GraphUnits
import nl.hnogames.domoticz.ui.graph.SeriesMapper

/** Graph rows to the cache text of a graph widget: the same mapping as the graph screen, then [GraphWidgetCache]. Pure. */
object GraphWidgetData {
    /**
     * The cache text for [rows] of [spec], with the units of the server ([tempSign] "C" or "F", [windSign]); null when the rows
     * give no series to draw (the server had no data), so the caller keeps the cache it has.
     */
    @JvmStatic
    fun cacheJson(rows: List<RawPoint>, spec: GraphWidgetSpec, tempSign: String?, windSign: String?): String? {
        val mapped = SeriesMapper.map(rows, spec.sensor, spec.range, tempSign)
        val series = GraphUnits.fill(mapped, spec.sensor, spec.unitsObject(), windSign)
        return GraphWidgetCache.encode(spec.range, series)
    }
}
