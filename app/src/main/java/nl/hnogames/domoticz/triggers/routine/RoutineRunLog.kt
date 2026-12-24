package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import nl.hnogames.domoticz.triggers.TriggerEvent
import org.json.JSONArray
import org.json.JSONObject

/** Which way an event goes: a repeat is only a repeat in the same direction. */
enum class RunDirection {
    SCAN, ARRIVE, LEAVE;

    companion object {
        fun of(event: TriggerEvent) = when (event) {
            TriggerEvent.FIRE -> SCAN
            TriggerEvent.ENTER, TriggerEvent.CONNECT -> ARRIVE
            TriggerEvent.EXIT, TriggerEvent.DISCONNECT -> LEAVE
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
    val event: TriggerEvent,
    val state: RunState,
    val actions: List<ActionRecord> = emptyList(),
    /** The places of the checks that stopped the run; for unreadable checks only the unreadable ones. */
    val blocked: List<Int> = emptyList(),
)

/** The slice of SharedPreferences the log needs; lets tests run without Android. */
interface RoutineRunStore {
    fun get(key: String): String?

    /** Writes [value] and commits it. False when that failed. */
    fun put(key: String, value: String): Boolean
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
                o.getString("work"), o.getLong("time"), TriggerEvent.valueOf(o.getString("event")),
                RunState.valueOf(o.getString("state")),
                (0 until actions.length()).map { i ->
                    val a = actions.getJSONObject(i)
                    ActionRecord(ActionStatus.valueOf(a.getString("status")), a.optString("reason").ifEmpty { null })
                },
                o.optJSONArray("blocked")?.let { b -> (0 until b.length()).map { b.getInt(it) } }.orEmpty(),
            )
        }
    } catch (e: Exception) {
        null
    }

    fun record(routineId: String, run: RoutineRunRecord): Boolean = write(RUN + routineId) {
        val actions = JSONArray()
        for (a in run.actions) actions.put(JSONObject().put("status", a.status.name).putOpt("reason", a.reason))
        JSONObject().put("work", run.workId).put("time", run.eventTime).put("event", run.event.name)
            .put("state", run.state.name).put("actions", actions).put("blocked", JSONArray(run.blocked)).toString()
    }

    /** The direction and event time of the last run of the routine that passed the debounce. */
    fun accepted(routineId: String): Pair<RunDirection, Long>? = try {
        read(ACCEPTED + routineId)?.let { RunDirection.valueOf(it.getString("direction")) to it.getLong("time") }
    } catch (e: Exception) {
        null
    }

    fun accept(routineId: String, direction: RunDirection, eventTime: Long): Boolean = write(ACCEPTED + routineId) {
        JSONObject().put("direction", direction.name).put("time", eventTime).toString()
    }

    /** The run of the routine that was queued last. */
    fun queued(routineId: String): QueuedRun? = try {
        read(QUEUED + routineId)?.let {
            QueuedRun(RunDirection.valueOf(it.getString("direction")), it.getLong("generation"), it.getLong("time"))
        }
    } catch (e: Exception) {
        null
    }

    fun queue(routineId: String, run: QueuedRun): Boolean = write(QUEUED + routineId) {
        JSONObject().put("direction", run.direction.name).put("generation", run.generation).put("time", run.eventTime)
            .toString()
    }

    fun unqueue(routineId: String): Boolean = write(QUEUED + routineId) { "" }

    /**
     * [tell]s the user that the claims cannot be told, unless that was done a short while ago. Only remembered when [tell]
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
        private const val QUEUED = "queued|"
        private const val UNKNOWN_NOTICE = "unknown_notified"

        @JvmStatic
        fun of(context: Context): RoutineRunLog {
            val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            return RoutineRunLog(object : RoutineRunStore {
                override fun get(key: String): String? = prefs.getString(key, null)
                override fun put(key: String, value: String): Boolean = prefs.edit().putString(key, value).commit()
            })
        }
    }
}
