package nl.hnogames.domoticz.triggers.routine

import android.content.SharedPreferences

/** The default preferences as [RoutineStore] and [RoutineUpgrade] use them: one edit and one commit per write. */
internal class SharedRoutinePrefs(private val prefs: SharedPreferences) : RoutinePrefs, UpgradePrefs {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun all(): Map<String, Any?> = prefs.all

    override fun commit(values: Map<String, String>, removals: Set<String>): Boolean =
        commit(values, emptySet(), removals)

    override fun commit(strings: Map<String, String>, flags: Set<String>, removals: Set<String>): Boolean {
        val editor = prefs.edit()
        for (key in removals) editor.remove(key)
        for ((key, value) in strings) editor.putString(key, value)
        for (key in flags) editor.putBoolean(key, true)
        return editor.commit()
    }
}
