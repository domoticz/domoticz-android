package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.detail.GraphRange

/**
 * Where a tap on a graph widget goes. A tap always runs [GraphWidgetTapActivity], which decides at tap time (never when the
 * widget was drawn): the graph screen reads the active server and runs no app lock (that lives in MainActivity), so it is only
 * opened directly when it would show the widget's own server, no lock is set and the extras of the tap are sound.
 */
object GraphWidgetTap {
    enum class Target { GRAPH, MAIN }

    const val EXTRA_SERVER_ID = "graph_widget_server_id"
    const val EXTRA_SERVER_NAME = "graph_widget_server_name"
    const val EXTRA_IDX = "graph_widget_idx"
    const val EXTRA_SENSOR = "graph_widget_sensor"
    const val EXTRA_RANGE = "graph_widget_range"
    const val EXTRA_TITLE = "graph_widget_title"

    @JvmStatic
    fun target(securityEnabled: Boolean, pinnedIsActive: Boolean): Target =
        if (securityEnabled || !pinnedIsActive) Target.MAIN else Target.GRAPH

    /** The range of a tap's [param] text; null when it is none of the ranges. */
    @JvmStatic
    fun rangeOf(param: String?): GraphRange? = GraphRange.values().firstOrNull { it.param == param }

    /** Whether the extras of a tap name a graph the graph screen can open: a real idx, a known sensor and range. */
    @JvmStatic
    fun valid(idx: Int, sensor: String?, range: String?): Boolean =
        idx > 0 && GraphRange.typeFor(sensor) != null && rangeOf(range) != null

    /** [target], but a tap whose extras are missing or invalid always opens the app. */
    @JvmStatic
    fun decide(securityEnabled: Boolean, pinnedIsActive: Boolean, idx: Int, sensor: String?, range: String?): Target =
        if (!valid(idx, sensor, range)) Target.MAIN else target(securityEnabled, pinnedIsActive)
}
