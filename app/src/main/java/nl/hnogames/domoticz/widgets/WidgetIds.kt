package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

/** The placed widgets of both providers: the device widget ([DomoticzWidget]) and the graph widget. */
object WidgetIds {
    /** Class name of the graph provider; by name so callers that only need the ids do not load it. */
    const val GRAPH_PROVIDER = "nl.hnogames.domoticz.widgets.GraphWidget"

    /** Every placed widget id of both providers, each once, in ascending order; empty when none is placed. */
    @JvmStatic
    fun all(context: Context): IntArray {
        val app = context.applicationContext
        val awm = AppWidgetManager.getInstance(app)
        return merge(
            awm.getAppWidgetIds(ComponentName(app, DomoticzWidget::class.java)),
            awm.getAppWidgetIds(ComponentName(app.packageName, GRAPH_PROVIDER))
        )
    }

    /** True when the placed widget [widgetId] belongs to the graph provider (an id that is not placed is false). */
    @JvmStatic
    fun isGraphWidget(context: Context, widgetId: Int): Boolean {
        val app = context.applicationContext
        return AppWidgetManager.getInstance(app).getAppWidgetInfo(widgetId)?.provider?.className == GRAPH_PROVIDER
    }

    /** The union of [a] and [b], without duplicates, ascending. */
    @JvmStatic
    fun merge(a: IntArray, b: IntArray): IntArray = (a.asList() + b.asList()).distinct().sorted().toIntArray()
}
