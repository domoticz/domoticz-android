package nl.hnogames.domoticz.triggers

import com.google.gson.Gson
import com.google.gson.JsonObject

/** The slice of SharedPreferences the store needs; lets tests run without Android. */
interface TriggerPrefs {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

/**
 * Reads and writes the stored trigger lists under their existing pref keys.
 * Reads never write. A list that cannot be parsed reads as empty; before a save replaces such
 * a value, the old text is copied to "<key>_unparsed_backup" so it can be recovered. The backup keeps the newest
 * unreadable text: it is only left alone when it already equals the text being replaced.
 * Backups can hold plaintext switch passwords, so they are never exported or imported ([isBackupKey]).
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

    /** True when the key holds something that is not a readable list. */
    fun isUnreadable(kind: TriggerKind): Boolean =
        TriggerJson.parse(gson, prefs.getString(kind.prefKey), kind.dtoClass) is TriggerJson.Parsed.Invalid

    /** The stored entries of [kind] as raw JSON objects, in stored order; empty when the list is missing or unreadable. */
    fun rawEntries(kind: TriggerKind): List<JsonObject> {
        val array = TriggerJson.parseArray(prefs.getString(kind.prefKey)) ?: return emptyList()
        return array.filter { it != null && it.isJsonObject }.map { it.asJsonObject }
    }

    /** [carried]: see [TriggerJson.serialize]. */
    @JvmOverloads
    fun <T : Any> save(kind: TriggerKind, items: List<T>, carried: List<JsonObject> = emptyList()) {
        val previous = prefs.getString(kind.prefKey)
        if (previous != null && isUnreadable(kind) && previous != "null" && previous.isNotBlank() &&
            prefs.getString(backupKey(kind)) != previous
        ) prefs.putString(backupKey(kind), previous)
        prefs.putString(kind.prefKey, TriggerJson.serialize(gson, items, previous, kind, carried))
    }

    companion object {
        private const val BACKUP_SUFFIX = "_unparsed_backup"

        fun backupKey(kind: TriggerKind) = kind.prefKey + BACKUP_SUFFIX

        /** True for the pref keys of unreadable-list backups; settings export and import skip them. */
        @JvmStatic
        fun isBackupKey(key: String?): Boolean = key != null && key.endsWith(BACKUP_SUFFIX)
    }
}
