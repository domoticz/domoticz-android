package nl.hnogames.domoticz.ui.device.range

import android.app.Application
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.history.AndroidTimerWriter
import nl.hnogames.domoticz.ui.device.history.WriteOutcome
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import org.json.JSONObject

/**
 * The [RangeFetch] and [RangeWriter] on the Domoticz API. Like [AndroidTimerWriter] it notes the active server when a request
 * starts: an answer that arrives after a server switch is a failure. Saving needs admin rights; a non-admin gets HTTP 403 or
 * a status ERR reply.
 */
class AndroidRangeWriter(private val app: Application) : RangeFetch, RangeWriter {
    private fun serverKey(): String = runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty()

    override fun fetch(idx: Int, cb: (FetchOutcome) -> Unit) {
        val started = serverKey()
        try {
            StaticHelper.getDomoticz(app).getDevice(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: java.util.ArrayList<DevicesInfo>?) {}

                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) =
                    cb(sameServer(started, serverKey(), fetchOutcomeOf(mDevicesInfo)))

                override fun onError(error: Exception?) = cb(sameServer(started, serverKey(), FetchOutcome.Failed(error)))
            }, idx, false)
        } catch (e: Exception) {
            cb(FetchOutcome.Failed(e))
        }
    }

    override fun setRanges(idx: Int, name: String, description: String, colorJson: String, cb: (WriteOutcome) -> Unit) {
        val started = serverKey()
        try {
            StaticHelper.getDomoticz(app).setColorRanges(idx, name, description, colorJson, object : setCommandReceiver {
                override fun onReceiveResult(result: String?) =
                    cb(AndroidTimerWriter.sameServer(started, serverKey(), outcomeOf(result)))

                override fun onError(error: Exception?) =
                    cb(AndroidTimerWriter.sameServer(started, serverKey(), failedOf(error)))
            })
        } catch (e: Exception) {
            cb(WriteOutcome.Failed(e))
        }
    }

    companion object {
        /** status OK is [WriteOutcome.Ok]; anything else is a refusal (an ERR reply is what a non-admin gets). */
        internal fun outcomeOf(result: String?): WriteOutcome = AndroidTimerWriter.outcomeOf(result)

        /** An error is a failure; HTTP 403 is marked forbidden. */
        internal fun failedOf(error: Exception?): WriteOutcome = AndroidTimerWriter.failedOf(error)

        /** The device as [FreshDevice]; [FetchOutcome.Missing] for null. A `Color` that is not text (an object) is read as its JSON. */
        internal fun fetchOutcomeOf(device: DevicesInfo?): FetchOutcome {
            if (device == null) return FetchOutcome.Missing
            val color = try {
                JSONObject(device.jsonObject).opt("Color")
            } catch (e: Exception) {
                return FetchOutcome.Failed(e)
            }
            val text = if (color == null || color == JSONObject.NULL) "" else color.toString()
            return FetchOutcome.Found(FreshDevice(device.name.orEmpty(), device.description.orEmpty(), text))
        }

        /** [outcome] when the server is still the one the request started on, else a failure. */
        internal fun sameServer(started: String, now: String, outcome: FetchOutcome): FetchOutcome =
            if (started == now) outcome else FetchOutcome.Failed(IllegalStateException("The server changed during the request"))
    }
}
