package nl.hnogames.domoticz.widgets

/**
 * Where a tap on a graph widget goes. The graph screen always reads the active server and runs no app lock (that lives in
 * MainActivity), so it is only opened directly when it would show the widget's own server and no lock is set.
 */
object GraphWidgetTap {
    enum class Target { GRAPH, MAIN }

    @JvmStatic
    fun target(securityEnabled: Boolean, pinnedIsActive: Boolean): Target =
        if (securityEnabled || !pinnedIsActive) Target.MAIN else Target.GRAPH
}
