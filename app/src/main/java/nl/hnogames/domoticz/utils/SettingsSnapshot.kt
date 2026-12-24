package nl.hnogames.domoticz.utils

import android.content.Context
import androidx.preference.PreferenceManager
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters

/**
 * The settings that need MainActivity to be recreated when they change (theme, drawer items,
 * start screen, language, dashboard/list behaviour, multi server). MainActivity takes a snapshot
 * before opening Settings and compares it on return, whatever result code Settings reports.
 */
class SettingsSnapshot private constructor(private val values: Map<String, String>) {

    fun differsFrom(other: SettingsSnapshot): Boolean = values != other.values

    override fun equals(other: Any?): Boolean = other is SettingsSnapshot && values == other.values

    override fun hashCode(): Int = values.hashCode()

    companion object {
        /** Preference keys, see SharedPrefUtil. With [ownStarters] the routines say what the menu offers. */
        fun keys(ownStarters: Boolean): List<String> =
            if (!ownStarters) KEYS else KEYS - setOf("qr_codes", "speech_commands") + RoutineStore.KEY

        private val KEYS: List<String> = listOf(
            // ThemeManager keeps Scoop's keys: theme index and night mode (darkTheme is a valueless preference)
            "com.ftinc.scoop.preference.FLAVOR_KEY",
            "com.ftinc.scoop.preference.DAY_NIGHT_KEY",
            // ServerUtil (domoticzapi)
            "remote_servers",
            "active_server",
            // read only at creation / menu inflation
            "enableQRCode",
            "qr_codes",
            "enableSpeech",
            "speech_commands",
            "talkBack",
            "show_nav_items",
            "startup_nav",
            "displayLanguage",
            "enableMultiServers",
            "dashboardShowClock",
            "dashboardShowPlans",
            "dashboardShowCamera",
            "showRangeBars",
            "sortCustom",
            "lockSortCustom",
            "tempMinValue",
            "tempMaxValue",
        )

        /** Builds a snapshot from the contents of a SharedPreferences (getAll()). */
        @JvmStatic
        fun from(all: Map<String, *>?, ownStarters: Boolean = RoutineStarters.OWN_STARTERS): SettingsSnapshot {
            val map = HashMap<String, String>()
            for (key in keys(ownStarters)) {
                val value = all?.get(key) ?: continue
                map[key] = if (value is Set<*>) {
                    value.map { it.toString() }.sorted().joinToString("\u0001")
                } else {
                    value.toString()
                }
            }
            return SettingsSnapshot(map)
        }

        @JvmStatic
        fun capture(context: Context): SettingsSnapshot =
            from(PreferenceManager.getDefaultSharedPreferences(context).all)
    }
}
