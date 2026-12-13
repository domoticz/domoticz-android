package nl.hnogames.domoticz.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.fragment.app.Fragment
import nl.hnogames.domoticz.GraphActivity
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.LogKind
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.device.SensorLogRoute
import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.device.detail.GraphRequest
import nl.hnogames.domoticz.ui.device.history.DeviceHistory
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues

/** The Log button of a sensor card: opens the text log or the history graph that [SensorLogRoute] picks. */
object SensorLogs {
    private val mapper = DeviceUiMapper(MapperConfig(), AndroidLabelSource)

    /** The page [device] is a sensor of, or null when it is not a sensor (it then has a switch log). */
    @JvmStatic
    fun kindOf(device: DevicesInfo): LogKind? =
        SensorLogRoute.kindOf(mapper.fromDevice(device).family, device.type, device.subType, device.typeImg)

    /** Opens the log of [device] as a sensor of [kind]: the graph in its activity, the text or switch log in the history sheet of [page]. */
    @JvmStatic
    fun show(page: Fragment, device: DevicesInfo, kind: LogKind) {
        val context = page.context ?: return
        val family = mapper.fromDevice(device).family
        val route = SensorLogRoute.route(SensorLogRoute.subjectOf(device, family), kind, translator(context))
        when (route) {
            is SensorLogRoute.Graph -> openGraph(context, device.idx, route)
            SensorLogRoute.TextLog, SensorLogRoute.SwitchLog -> DeviceHistory.showSensorLog(page, device, route)
        }
    }

    /** The weather title in the language of the server, as the legacy Weather page did; the plain type without one. */
    private fun translator(context: Context): (String, String) -> String {
        val language = runCatching { SharedPrefUtil(context).savedLanguage?.jsonObject }.getOrNull()
        return if (language == null) { type, _ -> type } else { type, fallback -> language.optString(type, fallback) }
    }

    private fun openGraph(context: Context, idx: Int, route: SensorLogRoute.Graph) {
        val request = GraphRequest(idx, DomoticzValues.Graph.Range.DAY, route.type)
        val intent = Intent(context, GraphActivity::class.java)
        for ((k, v) in GraphMath.launchExtras(request, route.title)) {
            when (v) {
                is Int -> intent.putExtra(k, v)
                is String -> intent.putExtra(k, v)
            }
        }
        intent.putExtra("STEPS", route.steps)
        var c: Context? = context
        while (c is ContextWrapper && c !is Activity) c = c.baseContext
        if (c !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        (c ?: context).startActivity(intent)
    }
}
