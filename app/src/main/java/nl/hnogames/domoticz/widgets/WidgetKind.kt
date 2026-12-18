package nl.hnogames.domoticz.widgets

/** The values of WidgetEntity.kind: a device or scene widget, or a graph widget (its cacheJson is a [GraphWidgetCache], never a device). */
object WidgetKind {
    const val DEVICE = "device"
    const val GRAPH = "graph"

    @JvmStatic
    fun isGraph(kind: String?): Boolean = kind == GRAPH
}
