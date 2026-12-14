package nl.hnogames.domoticz.ui.device.history

import android.app.Application
import com.android.volley.VolleyError
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.speech.SwitchResponse
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver

/**
 * The [TimerWriter] on the Domoticz API. As [AndroidHistorySource] it notes the active server when a request starts: an
 * answer that arrives after a server switch is a failure. The commands are admin only; a non-admin gets HTTP 403, which
 * reaches the receiver as the VolleyError itself.
 */
class AndroidTimerWriter(private val app: Application) : TimerWriter {
    private fun serverKey(): String = runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty()

    override fun setActive(subject: HistorySubject, timerIdx: Int, active: Boolean, cb: (WriteOutcome) -> Unit) {
        val started = serverKey()
        try {
            StaticHelper.getDomoticz(app).setTimerActive(timerIdx, subject.timersAreScene, active, object : setCommandReceiver {
                override fun onReceiveResult(result: String?) = cb(sameServer(started, serverKey(), outcomeOf(result)))

                override fun onError(error: Exception?) = cb(sameServer(started, serverKey(), failedOf(error)))
            })
        } catch (e: Exception) {
            cb(WriteOutcome.Failed(e))
        }
    }

    companion object {
        /** status OK is [WriteOutcome.Ok]; anything else is a refusal with the reason of the server. */
        internal fun outcomeOf(result: String?): WriteOutcome =
            if (SwitchResponse.isOk(result)) WriteOutcome.Ok else WriteOutcome.Refused(SwitchResponse.reason(result))

        internal fun failedOf(error: Exception?): WriteOutcome =
            WriteOutcome.Failed(error, error is VolleyError && error.networkResponse?.statusCode == 403)

        /**
         * [outcome] when the server is still the one the request started on, else a failure. A late OK from a previous server
         * is a failure on purpose: the sheet shows that server's timers and is stale.
         */
        internal fun sameServer(started: String, now: String, outcome: WriteOutcome): WriteOutcome =
            if (started == now) outcome else WriteOutcome.Failed(IllegalStateException("The server changed during the request"))
    }
}
