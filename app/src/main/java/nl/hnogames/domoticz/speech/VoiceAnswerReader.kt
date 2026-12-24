package nl.hnogames.domoticz.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticz.triggers.routine.FACTS_TIMEOUT_MS
import nl.hnogames.domoticz.triggers.routine.SensorValues
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SunRiseInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.SunRiseReceiver

/** One device as read just now, with the units and the clock of its server. */
class VoiceRead(val device: DevicesInfo, val units: SensorValues.Units, val serverTime: String?)

/** Reads one device from the catalog's server, past every cache. Only reads: nothing here sends a command. Main thread. */
object VoiceAnswerReader {
    /** [done] is called once, with null when the device could not be read. */
    fun read(app: Context, serverId: String?, serverName: String?, idx: Int, done: (VoiceRead?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        var answered = false
        var device: DevicesInfo? = null
        var units = SensorValues.Units()
        var serverTime: String? = null
        var waiting = 2
        lateinit var timeout: Runnable
        fun finish() {
            if (answered) return
            answered = true
            main.removeCallbacks(timeout)
            done(device?.let { VoiceRead(it, units, serverTime) })
        }
        timeout = Runnable { finish() }
        fun arrived() {
            if (--waiting == 0) finish()
        }
        try {
            val util = StaticHelper.getServerUtil(app)
            val found = TriggerExecutor.resolveServer(util.serverList, serverId, serverName, util.activeServer)
            val server = (found as? TriggerServer.Found)?.server ?: return finish()
            val config = server.getConfigInfo(app)
            units = SensorValues.Units(config?.tempSign.orEmpty().ifEmpty { "C" }, config?.windSign.orEmpty())
            val domoticz = WidgetDomoticz.forServer(app, server)
            main.postDelayed(timeout, FACTS_TIMEOUT_MS)
            domoticz.getSunRiseFresh(object : SunRiseReceiver {
                override fun onReceive(info: SunRiseInfo?) {
                    serverTime = info?.serverTime
                    arrived()
                }

                override fun onError(error: Exception?) = arrived()
            })
            domoticz.getDevicesByIdsFresh(object : DevicesReceiver {
                override fun onReceiveDevices(devices: ArrayList<DevicesInfo>?) {
                    device = devices?.firstOrNull { it.idx == idx }
                    arrived()
                }

                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) = arrived()

                override fun onError(error: Exception?) = arrived()
            }, listOf(idx))
        } catch (e: Exception) {
            finish()
        }
    }
}
