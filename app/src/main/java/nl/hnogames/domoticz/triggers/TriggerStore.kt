package nl.hnogames.domoticz.triggers

import com.google.gson.Gson

/** The slice of SharedPreferences the store needs; lets tests run without Android. */
interface TriggerPrefs {
    fun getString(key: String): String?
}

/**
 * Reads the stored trigger lists under their pref keys; nothing writes them any more. A list that cannot be parsed reads
 * as empty. Earlier versions copied such a text to "<key>_unparsed_backup" before replacing it; those backups can hold
 * plaintext switch passwords, so they are never exported or imported ([isBackupKey]).
 */
class TriggerStore(private val prefs: TriggerPrefs, private val gson: Gson = Gson()) {

    fun contains(kind: TriggerKind): Boolean = prefs.getString(kind.prefKey) != null

    /** Entries of [kind]; empty when the key is missing, "null" or unreadable. */
    @Suppress("UNCHECKED_CAST")
    fun <T> load(kind: TriggerKind): List<T> =
        when (val p = TriggerJson.parse(gson, prefs.getString(kind.prefKey), kind.dtoClass)) {
            is TriggerJson.Parsed.Ok -> p.items as List<T>
            else -> emptyList()
        }

    companion object {
        private const val BACKUP_SUFFIX = "_unparsed_backup"

        fun backupKey(kind: TriggerKind) = kind.prefKey + BACKUP_SUFFIX

        /** True for the pref keys of unreadable-list backups; settings export and import skip them. */
        @JvmStatic
        fun isBackupKey(key: String?): Boolean = key != null && key.endsWith(BACKUP_SUFFIX)
    }
}
