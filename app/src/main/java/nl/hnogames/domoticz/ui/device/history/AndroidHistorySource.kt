package nl.hnogames.domoticz.ui.device.history

import android.app.Application
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.NotificationInfo
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo
import nl.hnogames.domoticzapi.Interfaces.NotificationReceiver
import nl.hnogames.domoticzapi.Interfaces.SwitchLogReceiver
import nl.hnogames.domoticzapi.Interfaces.SwitchTimerReceiver

/**
 * The [HistorySource] on the Domoticz API. Call it from the main thread, as Volley and [StaticHelper] expect; Volley answers
 * on the main thread too. The active server is noted when a request starts: an answer that arrives after a server switch
 * is a failure, not rows of another server.
 */
class AndroidHistorySource(private val app: Application) : HistorySource {
    private fun serverKey(): String = runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty()

    override fun log(subject: HistorySubject, cb: (Outcome<SwitchLogInfo>) -> Unit) {
        val started = serverKey()
        val log = subject.log
        if (log == null) {
            cb(Outcome.Empty)
            return
        }
        val receiver = object : SwitchLogReceiver {
            override fun onReceiveSwitches(switcheLogs: java.util.ArrayList<SwitchLogInfo>?) =
                cb(sameServer(started, serverKey(), outcomeOf(switcheLogs)))

            override fun onError(error: Exception?) = cb(sameServer(started, serverKey(), Outcome.Failed(error)))
        }
        request(cb) {
            val domoticz = StaticHelper.getDomoticz(app)
            when (log) {
                LogSource.SWITCH -> domoticz.getSwitchLogs(subject.idx, receiver)
                LogSource.SCENE -> domoticz.getSceneLogs(subject.idx, receiver)
                LogSource.TEXT -> domoticz.getTextLogs(subject.idx, receiver)
            }
        }
    }

    override fun timers(subject: HistorySubject, cb: (Outcome<SwitchTimerInfo>) -> Unit) {
        val started = serverKey()
        request(cb) {
            StaticHelper.getDomoticz(app).getSwitchTimers(subject.idx, object : SwitchTimerReceiver {
                override fun onReceiveSwitchTimers(switchTimers: java.util.ArrayList<SwitchTimerInfo>?) =
                    cb(sameServer(started, serverKey(), outcomeOf(switchTimers)))

                override fun onError(error: Exception?) = cb(sameServer(started, serverKey(), Outcome.Failed(error)))
            }, subject.timersAreScene)
        }
    }

    override fun notifications(subject: HistorySubject, cb: (Outcome<NotificationInfo>) -> Unit) {
        val started = serverKey()
        request(cb) {
            StaticHelper.getDomoticz(app).getNotifications(subject.idx, object : NotificationReceiver {
                override fun onReceiveNotifications(mNotificationInfos: java.util.ArrayList<NotificationInfo>?) =
                    cb(sameServer(started, serverKey(), outcomeOf(mNotificationInfos)))

                override fun onError(error: Exception?) = cb(sameServer(started, serverKey(), Outcome.Failed(error)))
            })
        }
    }

    private fun <T> request(cb: (Outcome<T>) -> Unit, call: () -> Unit) {
        try {
            call()
        } catch (e: Exception) {
            cb(Outcome.Failed(e))
        }
    }

    companion object {
        /** No rows (or no list at all) is [Outcome.Empty]. */
        internal fun <T> outcomeOf(rows: List<T>?): Outcome<T> = if (rows.isNullOrEmpty()) Outcome.Empty else Outcome.Rows(rows)

        /** [outcome] when the server is still the one the request started on, else a failure. */
        internal fun <T> sameServer(started: String, now: String, outcome: Outcome<T>): Outcome<T> =
            if (started == now) outcome else Outcome.Failed(IllegalStateException("The server changed during the request"))
    }
}
