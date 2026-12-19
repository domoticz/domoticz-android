package nl.hnogames.domoticz.triggers

import com.google.gson.Gson

/** The slice of SharedPreferences the store needs; lets tests run without Android. */
interface TriggerPrefs {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

/**
 * Reads and writes the stored trigger lists under their existing pref keys.
 * Reads never write. A list that cannot be parsed reads as empty; before a save replaces such
 * a value, the old text is copied to "<key>_unparsed_backup" (once) so it can be recovered.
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

    fun <T : Any> save(kind: TriggerKind, items: List<T>) {
        val previous = prefs.getString(kind.prefKey)
        if (previous != null && isUnreadable(kind) && previous != "null" && previous.isNotBlank() &&
            prefs.getString(backupKey(kind)) == null
        ) prefs.putString(backupKey(kind), previous)
        prefs.putString(kind.prefKey, TriggerJson.serialize(gson, items, previous, kind))
    }

    companion object {
        fun backupKey(kind: TriggerKind) = kind.prefKey + "_unparsed_backup"
    }
}
