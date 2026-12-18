package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.spark.RawPoint
import nl.hnogames.domoticzapi.Containers.GraphPointInfo

/** The rows of a `Domoticz.getGraphData` response as [RawPoint]s, for the graph screens, the detail sheet and the graph widget. */
internal object GraphRows {
    /** Every field of the row as text (a JSON null stays null), with the row's date. */
    fun raw(p: GraphPointInfo): RawPoint {
        val fields = HashMap<String, String?>()
        val json = p.jsonObject
        val names = json.keys()
        while (names.hasNext()) {
            val k = names.next()
            fields[k] = if (json.isNull(k)) null else json.optString(k)
        }
        return RawPoint(p.dateTime, fields)
    }

    fun rows(list: List<GraphPointInfo>?): List<RawPoint> = list.orEmpty().map { raw(it) }
}
