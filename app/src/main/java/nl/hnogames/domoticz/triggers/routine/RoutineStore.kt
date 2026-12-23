package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import androidx.preference.PreferenceManager
import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerKind

/** The slice of SharedPreferences the store needs; lets tests run without Android. */
interface RoutinePrefs {
    fun getString(key: String): String?

    /** Writes all [values] in one edit and commits it. False when the commit failed. */
    fun commit(values: Map<String, String>): Boolean
}

/** What came of saving or deleting a routine. */
enum class RoutineWrite {
    OK,

    /** The routine is not valid; nothing was written. */
    INVALID,

    /** The stored routine with this id is damaged or of a newer version and cannot be replaced; delete it first. */
    BLOCKED,

    /** The stored routines are of a newer version; nothing was written. */
    NEWER_VERSION,

    COMMIT_FAILED,
}

/**
 * The routines and their claims under their two keys, always written together. Reads never write. A value that cannot
 * be read is copied to "<key>_unparsed_backup" before it is overwritten; TriggerStore.isBackupKey keeps those out of
 * the settings export and import.
 */
class RoutineStore(private val prefs: RoutinePrefs) {

    fun list(): RoutineList = RoutineJson.read(prefs.getString(KEY))

    fun isClaimed(kind: TriggerKind, sourceId: String): ClaimState =
        RoutineClaims.state(list(), RoutineClaims.read(prefs.getString(CLAIMS_KEY)), kind, sourceId)

    /** Adds [routine], or replaces the one with its id. */
    fun save(routine: Routine): RoutineWrite {
        val entry = RoutineJson.readEntry(RoutineJson.toJson(routine))
        if (entry !is RoutineEntry.Ready) return RoutineWrite.INVALID
        return change { entries ->
            val at = entries.indexOfFirst { idOf(it) == routine.id }
            when {
                at < 0 -> entries.add(entry)
                entries[at] is RoutineEntry.Blocked -> return@change RoutineWrite.BLOCKED
                else -> entries[at] = entry
            }
            RoutineWrite.OK
        }
    }

    /** Removes [entry]: a ready one by its id, a blocked one by its stored text. */
    fun delete(entry: RoutineEntry): RoutineWrite = change { entries ->
        when (entry) {
            is RoutineEntry.Ready -> entries.removeAll { it is RoutineEntry.Ready && it.routine.id == entry.routine.id }
            is RoutineEntry.Blocked -> entries.remove(entry)
        }
        RoutineWrite.OK
    }

    private fun idOf(entry: RoutineEntry) = when (entry) {
        is RoutineEntry.Ready -> entry.routine.id
        is RoutineEntry.Blocked -> entry.id
    }

    private fun change(edit: (MutableList<RoutineEntry>) -> RoutineWrite): RoutineWrite {
        val raw = prefs.getString(KEY)
        val list = RoutineJson.read(raw)
        if ((list as? RoutineList.Ok)?.newer == true || (list as? RoutineList.Unreadable)?.newer == true)
            return RoutineWrite.NEWER_VERSION
        val ok = list as? RoutineList.Ok
        val entries = ok?.entries.orEmpty().toMutableList()
        val result = edit(entries)
        if (result != RoutineWrite.OK) return result

        val rawClaims = prefs.getString(CLAIMS_KEY)
        val claims = RoutineClaims.read(rawClaims)
        val unreadable = list is RoutineList.Unreadable
        val values = LinkedHashMap<String, String>()
        if (unreadable) backUp(values, KEY, raw, prefs.getString(backupKey(KEY)))
        if (claims == StoredClaims.Unreadable) backUp(values, CLAIMS_KEY, rawClaims, prefs.getString(backupKey(CLAIMS_KEY)))
        values[KEY] = RoutineJson.write(entries, ok?.extra ?: JsonObject())
        values[CLAIMS_KEY] = RoutineClaims.next(claims, entries, !unreadable)
        return if (prefs.commit(values)) RoutineWrite.OK else RoutineWrite.COMMIT_FAILED
    }

    companion object {
        const val KEY = "routines"
        const val CLAIMS_KEY = "routine_claims"

        fun backupKey(key: String) = key + "_unparsed_backup"

        @JvmStatic
        fun isRoutineKey(key: String?): Boolean = key == KEY || key == CLAIMS_KEY

        private fun backUp(values: MutableMap<String, String>, key: String, old: String?, backup: String?) {
            if (old != null && old != "null" && old.isNotBlank() && old != backup) values[backupKey(key)] = old
        }

        /**
         * What a settings import writes for the two routine keys, so that they never end up mismatched. An export
         * without routines leaves the current ones and their claims in place. Claims missing next to imported
         * routines are made from those routines; when those cannot be read, nothing is imported. Unreadable current values are backed up first.
         */
        @JvmStatic
        fun importValues(imported: Map<String, *>, current: String?, currentClaims: String?): Map<String, String> {
            val routines = imported[KEY] as? String ?: return emptyMap()
            val claims = imported[CLAIMS_KEY] as? String
                ?: (RoutineJson.read(routines) as? RoutineList.Ok)?.let { RoutineClaims.next(StoredClaims.Missing, it.entries, true) }
                ?: return emptyMap()
            val values = LinkedHashMap<String, String>()
            if (RoutineJson.read(current) is RoutineList.Unreadable) backUp(values, KEY, current, null)
            if (RoutineClaims.read(currentClaims) == StoredClaims.Unreadable) backUp(values, CLAIMS_KEY, currentClaims, null)
            values[KEY] = routines
            values[CLAIMS_KEY] = claims
            return values
        }

        /** The store on the default preferences. */
        @JvmStatic
        fun of(context: Context): RoutineStore {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            return RoutineStore(object : RoutinePrefs {
                override fun getString(key: String): String? = prefs.getString(key, null)
                override fun commit(values: Map<String, String>): Boolean {
                    val editor = prefs.edit()
                    for ((key, value) in values) editor.putString(key, value)
                    return editor.commit()
                }
            })
        }
    }
}
