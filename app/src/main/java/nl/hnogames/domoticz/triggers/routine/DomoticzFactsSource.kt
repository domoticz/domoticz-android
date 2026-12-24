package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Containers.SunRiseInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.SunRiseReceiver
import org.json.JSONObject

/** Reads from [server] through its pinned instance. Only reads: nothing here sends a command. Use on the main thread. */
class DomoticzFactsSource(private val app: Context, private val server: ServerInfo) : FactsSource {
    private val domoticz = WidgetDomoticz.forServer(app, server)

    override fun sun(done: (SunAnswer?) -> Unit) {
        domoticz.getSunRiseFresh(object : SunRiseReceiver {
            override fun onReceive(info: SunRiseInfo?) =
                done(info?.let { SunAnswer(it.sunrise, it.sunset, it.serverTime) })

            override fun onError(error: Exception?) = done(null)
        })
    }

    override fun devices(idx: List<Int>, done: (SensorAnswer?) -> Unit) {
        val config = server.getConfigInfo(app)
        val units = SensorValues.Units(config?.tempSign.orEmpty().ifEmpty { "C" }, config?.windSign.orEmpty())
        domoticz.getDevicesByIdsFresh(object : DevicesReceiver {
            override fun onReceiveDevices(devices: ArrayList<DevicesInfo>?) {
                val rows = devices?.mapNotNull { runCatching { JSONObject(it.jsonObject) }.getOrNull() }
                done(rows?.let { SensorAnswer(it, units) })
            }

            override fun onReceiveDevice(device: DevicesInfo?) = done(null)

            override fun onError(error: Exception?) = done(null)
        }, idx)
    }
}
