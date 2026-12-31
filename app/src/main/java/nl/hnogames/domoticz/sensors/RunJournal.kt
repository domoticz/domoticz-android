package nl.hnogames.domoticz.sensors

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** What asked for a run. */
enum class RunTrigger {
    PERIODIC, CHANGE, SEND_NOW, SOON, CHARGING, RETRY;

    companion object {
        /** [force] is null for a request which does not say. */
        fun of(faster: Boolean, retry: Boolean, soon: Boolean, force: Boolean?): RunTrigger = when {
            faster -> CHARGING
            retry -> RETRY
            soon -> SOON
            force == null -> PERIODIC
            force -> SEND_NOW
            else -> CHANGE
        }
    }
}

/** How the phone treated the app when a run started. [bucket] is null before Android 9. */
data class RunPhone(val bucket: Int?, val doze: Boolean, val unrestricted: Boolean)

/** How a run ended: a [SensorResult] name or one of the constants here. */
data class RunEnd(
    val result: String,
    val due: Int = 0,
    val sent: Int = 0,
    val millis: Long = 0,
    /** Set when Android stopped the run: its reason, or -1 before Android 12. */
    val stop: Int? = null,
    /** The gate kept some of the chosen sensors back, and not all of them. */
    val partHeld: Boolean = false,
) {
    val left: Int get() = (due - sent).coerceAtLeast(0)

    companion object {
        const val NOTHING_NEW = "NOTHING_NEW"
        const val NO_SENSORS = "NO_SENSORS"
        const val WAITING = "WAITING"
        /** The gate let none of the chosen sensors through. */
        const val HELD_BACK = "HELD_BACK"
        /** Ended on the way: stopped, turned off or another server. */
        const val INTERRUPTED = "INTERRUPTED"
        const val ERROR = "ERROR"
    }
}

/** [end] is null for a run which is still going, or which Android ended before it could say. */
data class RunEntry(
    val id: Long, val at: Long, val trigger: RunTrigger, val paused: Boolean, val phone: RunPhone, val end: RunEnd?,
)

/**
 * The last [SIZE] runs, to tell afterwards why nothing arrived. Only times, counts and states: never a value, an
 * address, a server or a device. In its own preferences file, as a write to that of [SensorStore] starts listeners.
 */
class RunJournal(private val prefs: SensorPrefs) {
    /** Oldest first. Empty when there is none or it cannot be read. */
    fun runs(): List<RunEntry> = synchronized(LOCK) {
        try {
            val stored = JSONArray(prefs.get(KEY) ?: return emptyList())
            (0 until stored.length()).mapNotNull { entry(stored.optJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Notes a run before it does anything, so that one which is killed shows. Gives what [end] takes. */
    fun start(at: Long, trigger: RunTrigger, paused: Boolean, phone: RunPhone): Long = synchronized(LOCK) {
        val runs = runs()
        val id = (runs.maxOfOrNull { it.id } ?: 0L) + 1
        keep(runs + RunEntry(id, at, trigger, paused, phone, null))
        id
    }

    fun end(id: Long, end: RunEnd): Unit = synchronized(LOCK) {
        keep(runs().map { if (it.id == id) it.copy(end = end) else it })
    }

    private fun keep(runs: List<RunEntry>) {
        prefs.put(KEY, JSONArray(runs.takeLast(SIZE).map(::json)).toString())
    }

    private fun json(run: RunEntry) = JSONObject()
        .put(ID, run.id).put(AT, run.at).put(TRIGGER, run.trigger.name).put(PAUSED, run.paused)
        .put(DOZE, run.phone.doze).put(UNRESTRICTED, run.phone.unrestricted).putOpt(BUCKET, run.phone.bucket)
        .apply {
            val end = run.end ?: return@apply
            put(RESULT, end.result).put(DUE, end.due).put(SENT, end.sent).put(MILLIS, end.millis).putOpt(STOP, end.stop)
            if (end.partHeld) put(PART_HELD, true)
        }

    private fun entry(json: JSONObject?): RunEntry? {
        if (json == null || !json.has(ID)) return null
        val trigger = RunTrigger.values().firstOrNull { it.name == json.optString(TRIGGER) } ?: return null
        val end = if (json.has(RESULT)) {
            RunEnd(
                json.optString(RESULT), json.optInt(DUE), json.optInt(SENT), json.optLong(MILLIS),
                if (json.has(STOP)) json.optInt(STOP) else null,
                json.optBoolean(PART_HELD),
            )
        } else {
            null
        }
        val phone = RunPhone(
            if (json.has(BUCKET)) json.optInt(BUCKET) else null, json.optBoolean(DOZE), json.optBoolean(UNRESTRICTED),
        )
        return RunEntry(json.optLong(ID), json.optLong(AT), trigger, json.optBoolean(PAUSED), phone, end)
    }

    companion object {
        /** Name of the preferences file. */
        const val FILE = "sensor_runs"
        const val SIZE = 20
        private val LOCK = Any()
        private const val KEY = "runs"
        private const val ID = "id"
        private const val AT = "at"
        private const val TRIGGER = "trigger"
        private const val PAUSED = "paused"
        private const val DOZE = "doze"
        private const val UNRESTRICTED = "unrestricted"
        private const val BUCKET = "bucket"
        private const val RESULT = "result"
        private const val DUE = "due"
        private const val SENT = "sent"
        private const val MILLIS = "millis"
        private const val STOP = "stop"
        private const val PART_HELD = "partHeld"

        fun of(context: Context): RunJournal {
            val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            return RunJournal(object : SensorPrefs {
                override fun get(key: String): String? = prefs.getString(key, null)
                override fun put(key: String, value: String): Boolean = prefs.edit().putString(key, value).commit()
            })
        }
    }
}
