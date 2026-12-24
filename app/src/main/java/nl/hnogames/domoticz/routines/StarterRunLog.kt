package nl.hnogames.domoticz.routines

import android.content.Context
import android.util.Log

/**
 * Text form of the last-run record. Key: `prefKey|id` (the pref key of the kind and the id of the entry). Value:
 * `epochMs|event|OUTCOME`. Nothing else is stored, in particular no password.
 */
object StarterRunCodec {
    private const val SEP = "|"

    /** The key of an entry; null when it has no id (nothing is recorded then). */
    fun key(kind: StarterKind, id: String?): String? = if (id == null) null else kind.prefKey + SEP + id

    fun encode(run: StarterLastRun): String = run.epochMs.toString() + SEP + run.event.name + SEP + run.outcome.name

    /** The record in [raw]; null when it is missing or not exactly three valid fields. */
    fun decode(raw: String?): StarterLastRun? {
        if (raw == null) return null
        val parts = raw.split(SEP)
        if (parts.size != 3) return null
        val epoch = parts[0].toLongOrNull()?.takeIf { it >= 0 } ?: return null
        val event = StarterEvent.values().firstOrNull { it.name == parts[1] } ?: return null
        val outcome = RunOutcome.values().firstOrNull { it.name == parts[2] } ?: return null
        return StarterLastRun(epoch, event, outcome)
    }
}

/** The slice of SharedPreferences the log needs; lets tests run without Android. */
interface StarterRunStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
}

/**
 * When each trigger entry last ran and what came of it, in its own preferences file ([FILE]), so the settings export
 * (which only reads the default preferences) never carries it. Reads and writes never throw.
 */
class StarterRunLog(private val store: StarterRunStore) {
    /** Stores [run] for the entry. Never throws: a failure is logged without the entry id and dropped. */
    fun record(kind: StarterKind, id: String?, run: StarterLastRun) {
        try {
            val key = StarterRunCodec.key(kind, id) ?: return
            store.put(key, StarterRunCodec.encode(run))
        } catch (e: Exception) {
            warn("Could not record the last $kind run: ${e.javaClass.simpleName}")
        }
    }

    /** Drops the stored run of the entry (a new entry that reuses an id must not show the old one). Never throws. */
    fun forget(kind: StarterKind, id: String?) {
        try {
            val key = StarterRunCodec.key(kind, id) ?: return
            store.remove(key)
        } catch (e: Exception) {
            warn("Could not forget the last $kind run: ${e.javaClass.simpleName}")
        }
    }

    /** The last run of the entry; null when none is stored or it is unreadable. */
    fun last(kind: StarterKind, id: String?): StarterLastRun? = try {
        StarterRunCodec.key(kind, id)?.let { StarterRunCodec.decode(store.get(it)) }
    } catch (e: Exception) {
        null
    }

    /** Logging must never be the thing that throws (android.util.Log is not available in plain JVM tests). */
    private fun warn(message: String) {
        runCatching { Log.w(TAG, message) }
    }

    companion object {
        /** Name of the preferences file. Not the default one, so it is never exported or imported. */
        const val FILE = "trigger_runs"
        private const val TAG = "StarterRunLog"

        @JvmStatic
        fun of(context: Context): StarterRunLog {
            val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            return StarterRunLog(object : StarterRunStore {
                override fun get(key: String): String? = prefs.getString(key, null)
                override fun put(key: String, value: String) {
                    prefs.edit().putString(key, value).apply()
                }

                override fun remove(key: String) {
                    prefs.edit().remove(key).apply()
                }
            })
        }
    }
}
