package nl.hnogames.domoticz.ui.device.history

import android.util.Log
import nl.hnogames.domoticz.utils.ServerErrors
import nl.hnogames.domoticzapi.Containers.NotificationInfo
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo
import org.json.JSONException
import java.time.Clock
import java.time.ZoneId
import java.util.Locale

private const val TAG = "HistoryLoader"

sealed interface TabState {
    data object Idle : TabState
    data object Loading : TabState
    data object Empty : TabState
    /** [server] is the message of a status ERR reply of the server ("" without one); null for any other failure. */
    data class Error(val server: String? = null) : TabState
    data class Ready(val items: List<HistoryItem>) : TabState
}

/** One row of a history tab. [id] is stable for a given position and content kind, for DiffUtil. */
sealed interface HistoryItem {
    val id: String

    data class DayHeader(val bucket: DayBucket) : HistoryItem {
        override val id: String get() = "day:$bucket"
    }

    /** [key] is the server idx of the row, else its date, title and user, with a counter when a key repeats. */
    data class Log(val entry: LogEntry, val key: String) : HistoryItem {
        override val id: String get() = "log:$key"
    }

    /** [busy]: a request to flip the active state of the timer is under way. */
    data class Timer(val row: TimerRow, val spec: TimerSpec, val busy: Boolean = false) : HistoryItem {
        override val id: String get() = "timer:${spec.idx}"
    }

    data class Notification(val row: NotificationRow, val idx: Int) : HistoryItem {
        override val id: String get() = "notification:$idx"
    }
}

/** What a server call delivered. */
sealed interface Outcome<out T> {
    data class Rows<T>(val rows: List<T>) : Outcome<T>
    data object Empty : Outcome<Nothing>
    data class Failed(val error: Throwable? = null) : Outcome<Nothing>
}

/**
 * The server calls behind the tabs: the log of [HistorySubject.log] (getSwitchLogs, getSceneLogs or getTextLogs), the timers
 * (getSwitchTimers, a scene timer when [HistorySubject.timersAreScene]) and getNotifications. The callback may run on any
 * thread the source uses; [HistoryLoader] expects it on the thread it is used from (the main thread).
 */
interface HistorySource {
    fun log(subject: HistorySubject, cb: (Outcome<SwitchLogInfo>) -> Unit)
    fun timers(subject: HistorySubject, cb: (Outcome<SwitchTimerInfo>) -> Unit)
    fun notifications(subject: HistorySubject, cb: (Outcome<NotificationInfo>) -> Unit)
}

object HistoryErrors {
    /**
     * Domoticz leaves "result" out of the reply for an empty list; Domoticz.GetResultRequest then fails on
     * response.getString("result") and passes the JSONException to the receiver's onError. That is no error, just no rows.
     * The message is "No value for result" on Android and "JSONObject["result"] not found." in org.json; other messages
     * that merely mention a result are errors.
     */
    fun isNoResult(e: Throwable?): Boolean {
        if (e !is JSONException) return false
        val m = e.message ?: return false
        return m.startsWith("No value for result") || m.contains("[\"result\"] not found")
    }
}

/**
 * Loads the tabs of one [subject] lazily: nothing is requested until [load], and each tab loads once (again only after an error).
 * Not thread safe; use it from the main thread. After [close] results are dropped and the listener is not called.
 * A result of an earlier load of a tab (before a retry) is ignored. Set the listener first, then read [state] of each tab
 * (read state(tab) after setListener), so no change is missed.
 */
class HistoryLoader(
    private val subject: HistorySubject,
    private val source: HistorySource,
    private val clock: Clock,
    private val zone: ZoneId,
    private val locale: Locale,
    private val dayMonth: DayMonthPattern = DayMonthPattern.PLATFORM
) {
    private val states = HashMap<HistoryTab, TabState>()
    private var listener: ((HistoryTab, TabState) -> Unit)? = null
    private var closed = false
    private val generation = HashMap<HistoryTab, Int>()

    fun state(tab: HistoryTab): TabState = states[tab] ?: TabState.Idle

    fun setListener(l: ((HistoryTab, TabState) -> Unit)?) {
        listener = l
    }

    /** Starts loading [tab] when it is Idle or Error and the subject has it. */
    fun load(tab: HistoryTab) {
        if (closed || tab !in subject.tabs) return
        val s = state(tab)
        if (s != TabState.Idle && s !is TabState.Error) return
        val gen = (generation[tab] ?: 0) + 1
        generation[tab] = gen
        set(tab, TabState.Loading)
        when (tab) {
            HistoryTab.LOG -> source.log(subject) { finish(tab, gen, it, ::logItems) }
            HistoryTab.TIMERS -> source.timers(subject) { finish(tab, gen, it, ::timerItems) }
            HistoryTab.NOTIFICATIONS -> source.notifications(subject) { finish(tab, gen, it, ::notificationItems) }
        }
    }

    /** Loads [tab] again, but only after an error. */
    fun retry(tab: HistoryTab) {
        if (state(tab) is TabState.Error) load(tab)
    }

    /**
     * Sets the active state of the timer with server idx [timerIdx] in the Ready timers tab and notifies the listener.
     * Returns the previous value, or null when the tab is not Ready or has no such row (nothing changes then).
     */
    fun setTimerActive(timerIdx: Int, active: Boolean): Boolean? {
        if (closed) return null
        val ready = state(HistoryTab.TIMERS) as? TabState.Ready ?: return null
        val at = ready.items.indexOfFirst { it is HistoryItem.Timer && it.spec.idx == timerIdx }
        if (at < 0) return null
        val old = ready.items[at] as HistoryItem.Timer
        val items = ready.items.toMutableList()
        items[at] = old.copy(row = old.row.copy(active = active), spec = old.spec.copy(active = active))
        set(HistoryTab.TIMERS, TabState.Ready(items))
        return old.spec.active
    }

    fun close() {
        closed = true
        listener = null
    }

    private fun <T> finish(tab: HistoryTab, gen: Int, outcome: Outcome<T>, build: (List<T>) -> List<HistoryItem>) {
        if (closed || generation[tab] != gen || state(tab) != TabState.Loading) return
        val next = when (outcome) {
            is Outcome.Rows -> if (outcome.rows.isEmpty()) TabState.Empty else try {
                TabState.Ready(build(outcome.rows))
            } catch (e: Exception) {
                logError(tab, e)
                TabState.Error()
            }
            Outcome.Empty -> TabState.Empty
            is Outcome.Failed -> if (HistoryErrors.isNoResult(outcome.error)) TabState.Empty else TabState.Error(ServerErrors.serverMessage(outcome.error))
        }
        set(tab, next)
    }

    private fun logError(tab: HistoryTab, e: Exception) {
        try {
            Log.w(TAG, "Could not build the $tab rows", e)
        } catch (ignored: RuntimeException) {
            // android.util.Log is not available in plain JVM tests
        }
    }

    private fun set(tab: HistoryTab, s: TabState) {
        states[tab] = s
        listener?.invoke(tab, s)
    }

    private fun logItems(rows: List<SwitchLogInfo>): List<HistoryItem> {
        val entries = rows.map { LogFormatter.format(it, zone, subject.levelNames) }
        val items = ArrayList<HistoryItem>()
        val seen = HashMap<String, Int>()
        for ((bucket, group) in LogGrouping.group(entries, clock.withZone(zone))) {
            items.add(HistoryItem.DayHeader(bucket))
            for (e in group) {
                val base = e.idx?.toString() ?: "${e.rawDate}|${e.title}|${e.user}"
                val n = seen.merge(base, 1, Int::plus)!!
                items.add(HistoryItem.Log(e, if (n == 1) base else "$base#$n"))
            }
        }
        return items
    }

    private fun timerItems(rows: List<SwitchTimerInfo>): List<HistoryItem> = rows.map { t ->
        val spec = TimerSpec.from(t)
        HistoryItem.Timer(TimerFormatter.format(spec, locale, subject.dimmer, dayMonth, subject.levelNames), spec)
    }

    private fun notificationItems(rows: List<NotificationInfo>): List<HistoryItem> =
        rows.map { n -> HistoryItem.Notification(NotificationFormatter.format(n), n.idx) }
}
