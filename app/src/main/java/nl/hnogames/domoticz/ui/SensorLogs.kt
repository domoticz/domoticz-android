package nl.hnogames.domoticz.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.View
import android.widget.Toast
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.GraphActivity
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.dialog.DialogFactory
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.LogKind
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.device.SensorLogRoute
import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.device.detail.GraphRequest
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import nl.hnogames.domoticzapi.DomoticzValues
import nl.hnogames.domoticzapi.Interfaces.SwitchLogReceiver

/** The Log button of a sensor card: opens the text log or the history graph that [SensorLogRoute] picks. */
object SensorLogs {
    private val mapper = DeviceUiMapper(MapperConfig(), AndroidLabelSource)

    /** The page [device] is a sensor of, or null when it is not a sensor (it then has a switch log). */
    @JvmStatic
    fun kindOf(device: DevicesInfo): LogKind? =
        SensorLogRoute.kindOf(mapper.fromDevice(device).family, device.type, device.subType, device.typeImg)

    /** Opens the log of [device] as a sensor of [kind]. */
    @JvmStatic
    fun show(context: Context, anchor: View?, activity: Activity?, device: DevicesInfo, kind: LogKind) {
        val family = mapper.fromDevice(device).family
        val route = SensorLogRoute.route(SensorLogRoute.subjectOf(device, family), kind, translator(context))
        when (route) {
            is SensorLogRoute.Graph -> openGraph(context, device.idx, route)
            SensorLogRoute.TextLog -> showTextLog(context, anchor, activity, device)
            SensorLogRoute.SwitchLog -> DeviceDetailDialogs.showSwitchLogs(context, anchor, activity, device)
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

    private fun showTextLog(context: Context, anchor: View?, activity: Activity?, device: DevicesInfo) {
        StaticHelper.getDomoticz(context).getTextLogs(device.idx, object : SwitchLogReceiver {
            override fun onReceiveSwitches(switchesLogs: ArrayList<SwitchLogInfo>?) {
                if (switchesLogs == null) return
                if (switchesLogs.isEmpty()) {
                    Toast.makeText(context, "No logs found.", Toast.LENGTH_LONG).show()
                } else {
                    DialogFactory.adapterList(context, context.getString(R.string.button_status_log), DialogFactory.logAdapter(context, switchesLogs))
                }
            }

            override fun onError(error: Exception?) {
                UsefulBits.showSnackbar(context, anchor, R.string.error_logs, Snackbar.LENGTH_SHORT)
                if (activity is MainActivity) activity.Talk(R.string.error_logs)
            }
        })
    }
}
