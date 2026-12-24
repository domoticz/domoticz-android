package nl.hnogames.domoticz.preference

import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceScreen
import androidx.preference.TwoStatePreference

/** Which rows a search in the settings leaves. */
object SettingsSearch {
    fun matches(query: String?, vararg texts: CharSequence?): Boolean =
        query.isNullOrEmpty() || texts.any { it?.contains(query, ignoreCase = true) == true }

    /**
     * Shows the matching rows and then each group that has a row left. [children] is null for a row.
     * True when [node] is shown.
     */
    fun <T> filter(node: T, children: (T) -> List<T>?, matches: (T) -> Boolean, show: (T, Boolean) -> Unit): Boolean {
        val below = children(node)
        val shown = below?.map { filter(it, children, matches, show) }?.any { it } ?: matches(node)
        show(node, shown)
        return shown
    }
}

/** Rows that are no setting: only listed while not searching. */
private val UNSEARCHABLE = setOf("premium_settings", "premium_restore", "old_version")

private fun PreferenceGroup.rows(): List<Preference> = (0 until preferenceCount).map { getPreference(it) }

/** The summary as the row shows it. */
private fun Preference.shownSummary(): CharSequence? =
    (this as? TwoStatePreference)?.let { if (it.isChecked) it.summaryOn else it.summaryOff } ?: summary

fun PreferenceScreen.applySearch(query: String?) {
    rows().forEach { row ->
        SettingsSearch.filter(
            row,
            children = { (it as? PreferenceGroup)?.rows() },
            matches = {
                if (it.key in UNSEARCHABLE) query.isNullOrEmpty()
                else SettingsSearch.matches(query, it.title, it.shownSummary())
            },
            show = { preference, shown -> preference.isVisible = shown },
        )
    }
}
