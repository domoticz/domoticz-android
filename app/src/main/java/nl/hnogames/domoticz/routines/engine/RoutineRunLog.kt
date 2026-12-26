package nl.hnogames.domoticz.routines.engine

import android.content.Context
import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import org.json.JSONArray
import org.json.JSONObject

/** Which way an event goes: a repeat is only a repeat in the same direction. */
enum class RunDirection {
    SCAN, ARRIVE, LEAVE;

    companion object {
        fun of(event: StarterEvent) = when (event) {
            StarterEvent.FIRE -> SCAN
            StarterEvent.ENTER, StarterEvent.CONNECT -> ARRIVE
            StarterEvent.EXIT, StarterEvent.DISCONNECT -> LEAVE
        }
    }
}

enum class RunState {
    RUNNING,
    DONE,
    CHECKS_NOT_MATCHED,
    CHECKS_UNREADABLE,

    /** The process stopped during the run; it is never sent again. */
    INTERRUPTED,
}

enum class ActionStatus { SENT, ALREADY, REFUSED, NO_ANSWER, SERVER_MISSING, NOT_STARTED }

/** [reason] is a [RoutineRefusal] name or what the server said. */
data class ActionRecord(val status: ActionStatus, val reason: String? = null)

/** The last run of one routine. [actions] are in the order of the routine's actions, as far as known. */
data class RoutineRunRecord(
    val workId: String,
    val eventTime: Long,
    val event: StarterEvent,
    val state: RunState,
    val actions: List<ActionRecord> = emptyList(),
    /** The places of the checks that stopped the run; for unreadable checks only the unreadable ones. */
    val blocked: List<Int> = emptyList(),
    /** The "on" or "off" said with a voice phrase. */
    val spoken: SpeechAction = SpeechAction.TOGGLE,
)

/** The last run of a routine that passed the debounce. */
data class AcceptedRun(val direction: RunDirection, val eventTime: Long, val spoken: SpeechAction = SpeechAction.TOGGLE)

/** The slice of SharedPreferences the log needs; lets tests run without Android. */
interface RoutineRunStore {
    fun get(key: String): String?

    /** Writes [value] and commits it. False when that failed. */
    fun put(key: String, value: String): Boolean

    /** As [put] for several, in one commit where the store can. */
    fun putAll(values: Map<String, String>): Boolean = values.map { put(it.key, it.value) }.all { it }
}

/**
 * The last run of each routine and what the dispatcher has to remember, in its own preferences file ([FILE]), so the
 * settings export (which only reads the default preferences) never carries it. No password is ever part of it.
 * Reads and writes never throw.
 */
class RoutineRunLog(private val store: RoutineRunStore) {

    fun last(routineId: String): RoutineRunRecord? = try {
        read(RUN + routineId)?.let { o ->
            val actions = o.getJSONArray("actions")
            RoutineRunRecord(
                o.getString("work"), o.getLong("time"), StarterEvent.valueOf(o.getString("event")),
                RunState.valueOf(o.getString("state")),
                (0 until actions.length()).map { i ->
                    val a = actions.getJSONObject(i)
                    ActionRecord(ActionStatus.valueOf(a.getString("status")), a.optString("reason").ifEmpty { null })
                },
                o.optJSONArray("blocked")?.let { b -> (0 until b.length()).map { b.getInt(it) } }.orEmpty(),
                spoken(o),
            )
        }
    } catch (e: Exception) {
        null
    }

    /** Records the [runs], by routine id, of the routines that have none yet, together. */
    fun recordMissing(runs: Map<String, RoutineRunRecord>): Boolean = try {
        val values = runs.filterKeys { last(it) == null }.map { (id, run) -> RUN + id to json(run) }.toMap()
        values.isEmpty() || store.putAll(values)
    } catch (e: Exception) {
        false
    }

    fun record(routineId: String, run: RoutineRunRecord): Boolean = write(RUN + routineId) { json(run) }

    private fun json(run: RoutineRunRecord): String {
        val actions = JSONArray()
        for (a in run.actions) actions.put(JSONObject().put("status", a.status.name).putOpt("reason", a.reason))
        return JSONObject().put("work", run.workId).put("time", run.eventTime).put("event", run.event.name)
            .put("state", run.state.name).put("actions", actions).put("blocked", JSONArray(run.blocked)).putSpoken(run.spoken).toString()
    }

    /** The last run of the routine that passed the debounce. */
    fun accepted(routineId: String): AcceptedRun? = try {
        read(ACCEPTED + routineId)?.let {
            AcceptedRun(RunDirection.valueOf(it.getString("direction")), it.getLong("time"), spoken(it))
        }
    } catch (e: Exception) {
        null
    }

    fun accept(
        routineId: String, direction: RunDirection, eventTime: Long, spoken: SpeechAction = SpeechAction.TOGGLE,
    ): Boolean = write(ACCEPTED + routineId) {
        JSONObject().put("direction", direction.name).put("time", eventTime).putSpoken(spoken).toString()
    }

    /** The last event of the routine that was dropped as too old. */
    fun dropped(routineId: String): AcceptedRun? = try {
        read(DROPPED + routineId)?.let {
            AcceptedRun(RunDirection.valueOf(it.getString("direction")), it.getLong("time"), spoken(it))
        }
    } catch (e: Exception) {
        null
    }

    fun drop(routineId: String, direction: RunDirection, eventTime: Long, spoken: SpeechAction): Boolean =
        write(DROPPED + routineId) {
            JSONObject().put("direction", direction.name).put("time", eventTime).putSpoken(spoken).toString()
        }

    /** The run of the routine that was queued last. */
    fun queued(routineId: String): QueuedRun? = try {
        read(QUEUED + routineId)?.let {
            QueuedRun(
                RunDirection.valueOf(it.getString("direction")), it.getLong("generation"), it.getLong("time"), spoken(it),
                starter(it),
            )
        }
    } catch (e: Exception) {
        null
    }

    fun queue(routineId: String, run: QueuedRun): Boolean = write(QUEUED + routineId) {
        JSONObject().put("direction", run.direction.name).put("generation", run.generation).put("time", run.eventTime)
            .putSpoken(run.spoken).apply {
                run.latest?.let { put("kind", it.kind.name).put("source", it.source).put("event", it.event.name) }
            }.toString()
    }

    fun unqueue(routineId: String): Boolean = write(QUEUED + routineId) { "" }

    /**
     * [tell]s the user that it cannot be told what an event starts, unless that was done a short while ago. Only remembered when [tell]
     * says it could be shown.
     */
    fun takeUnknownNotice(now: Long, tell: () -> Boolean): Boolean {
        val last = try {
            store.get(UNKNOWN_NOTICE)?.toLongOrNull()
        } catch (e: Exception) {
            null
        }
        // a time in the future means the clock was set back
        if (last != null && now - last in 0 until UNKNOWN_NOTICE_EVERY_MS) return false
        if (!tell()) return false
        write(UNKNOWN_NOTICE) { now.toString() }
        return true
    }

    /** [tell]s the user that the conversion waits for [reason], once per reason; false: it could not be shown. */
    fun takeWaitingNotice(reason: String, tell: () -> Boolean) {
        try {
            if (store.get(WAITING_NOTICE) == reason) return
            if (!tell()) return
        } catch (e: Exception) {
            return
        }
        write(WAITING_NOTICE) { reason }
    }

    /** The conversion went through: the next time it does not is told again. */
    fun forgetWaitingNotice() {
        try {
            if (store.get(WAITING_NOTICE).isNullOrEmpty()) return
        } catch (e: Exception) {
            return
        }
        write(WAITING_NOTICE) { "" }
    }

    fun lapsedTold(): Boolean = try {
        !store.get(LAPSED_NOTICE).isNullOrEmpty()
    } catch (e: Exception) {
        true
    }

    /** [tell]s once what cannot be reached without premium; false: it could not be shown. */
    fun takeLapsedNotice(tell: () -> Boolean) {
        if (!lapsedTold()) takeEndNotice(tell)
    }

    /** [tell]s once per ended period that routines are paused; false: it could not be shown. */
    fun takePausedNotice(tell: () -> Boolean) {
        if (!pausedTold()) takeEndNotice(tell)
    }

    /** There is premium again. */
    fun resetPausedNotice() {
        if (pausedTold()) write(PAUSED_NOTICE) { "" }
    }

    private fun pausedTold(): Boolean = try {
        !store.get(PAUSED_NOTICE).isNullOrEmpty()
    } catch (e: Exception) {
        true
    }

    /** One of the two notices was shown, so the other one is not wanted. */
    private fun takeEndNotice(tell: () -> Boolean) {
        try {
            if (!tell()) return
        } catch (e: Exception) {
            return
        }
        write(LAPSED_NOTICE) { "told" }
        write(PAUSED_NOTICE) { "told" }
    }

    /** Entries written without a spoken word, and ones with a word this version does not know, have none. */
    private fun spoken(o: JSONObject) =
        SpeechAction.values().firstOrNull { it.name == o.optString("spoken") } ?: SpeechAction.TOGGLE

    private fun starter(o: JSONObject): StarterRef? {
        val kind = StarterKind.values().firstOrNull { it.name == o.optString("kind") } ?: return null
        val event = StarterEvent.values().firstOrNull { it.name == o.optString("event") } ?: return null
        return if (o.has("source")) StarterRef(kind, o.optString("source"), event) else null
    }

    private fun JSONObject.putSpoken(spoken: SpeechAction) =
        apply { if (spoken != SpeechAction.TOGGLE) put("spoken", spoken.name) }

    private fun read(key: String): JSONObject? = store.get(key)?.let { JSONObject(it) }

    private fun write(key: String, value: () -> String): Boolean = try {
        store.put(key, value())
    } catch (e: Exception) {
        false
    }

    companion object {
        /** Name of the preferences file. Not the default one, so it is never exported or imported. */
        const val FILE = "routine_runs"
        const val UNKNOWN_NOTICE_EVERY_MS = 6 * 60 * 60 * 1000L
        private const val RUN = "run|"
        private const val ACCEPTED = "accepted|"
        private const val DROPPED = "dropped|"
        private const val QUEUED = "queued|"
        private const val UNKNOWN_NOTICE = "unknown_notified"
        private const val WAITING_NOTICE = "upgrade_waiting_notified"
        private const val LAPSED_NOTICE = "lapsed_notified"
        private const val PAUSED_NOTICE = "paused_notified"

        @JvmStatic
        fun of(context: Context): RoutineRunLog {
            val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            return RoutineRunLog(object : RoutineRunStore {
                override fun get(key: String): String? = prefs.getString(key, null)
                override fun put(key: String, value: String): Boolean = prefs.edit().putString(key, value).commit()
                override fun putAll(values: Map<String, String>): Boolean =
                    prefs.edit().apply { values.forEach { (key, value) -> putString(key, value) } }.commit()
            })
        }
    }
}
