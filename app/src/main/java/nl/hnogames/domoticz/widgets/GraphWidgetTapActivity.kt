package nl.hnogames.domoticz.widgets

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import nl.hnogames.domoticz.GraphActivity
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.device.detail.GraphRequest
import nl.hnogames.domoticz.utils.SharedPrefUtil

/**
 * The target of every tap on a graph widget: not exported, no UI. At tap time it reads the startup lock setting and the active
 * server, and opens the graph screen only when [GraphWidgetTap.decide] allows it; otherwise (and for any missing or invalid
 * extra, or any failure) it opens [MainActivity], which runs the app lock. Nothing is decided when the widget is drawn.
 */
class GraphWidgetTapActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val next = try {
            route()
        } catch (e: Exception) {
            Log.w(TAG, "Routing a graph widget tap failed, opening the app", e)
            main()
        }
        try {
            startActivity(next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Log.w(TAG, "Opening the target of a graph widget tap failed", e)
        }
        finish()
    }

    private fun route(): Intent {
        val extras = intent?.extras ?: return main()
        val idx = extras.getInt(GraphWidgetTap.EXTRA_IDX, 0)
        val sensor = extras.getString(GraphWidgetTap.EXTRA_SENSOR)
        val range = extras.getString(GraphWidgetTap.EXTRA_RANGE)
        if (!GraphWidgetTap.valid(idx, sensor, range)) return main()
        val snapshot = WidgetDomoticz.snapshot(this)
        val server = snapshot.resolve(extras.getString(GraphWidgetTap.EXTRA_SERVER_ID), extras.getString(GraphWidgetTap.EXTRA_SERVER_NAME)).server
        val target = GraphWidgetTap.decide(SharedPrefUtil(this).isStartupSecurityEnabled, snapshot.isActive(server), idx, sensor, range)
        if (target != GraphWidgetTap.Target.GRAPH) return main()
        val type = GraphRange.typeFor(sensor) ?: return main()
        val title = extras.getString(GraphWidgetTap.EXTRA_TITLE).orEmpty().take(MAX_TITLE)
        return Intent(this, GraphActivity::class.java).also { i ->
            for ((k, v) in GraphMath.launchExtras(GraphRequest(idx, range!!, type), title)) {
                when (v) {
                    is Int -> i.putExtra(k, v)
                    is String -> i.putExtra(k, v)
                }
            }
        }
    }

    private fun main() = Intent(this, MainActivity::class.java)

    private companion object {
        const val TAG = "GraphWidgetTap"
        const val MAX_TITLE = 200
    }
}
