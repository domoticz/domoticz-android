package nl.hnogames.domoticz.widgets

import android.content.Context
import android.util.Log

/**
 * Remembers per provider which install of the app its last onUpdate saw. After an update the system resets every widget
 * to the initialLayout, so only then onUpdate draws the cache before the entitlement lookup. On any other onUpdate that
 * early draw would flash the content of a widget that is on the upsell screen.
 */
object WidgetUpdateMark {
    private const val PREFS = "widget_update_mark"

    /** Whether [installed] was not seen yet; it is remembered then. */
    internal fun isFirst(installed: Long, seen: () -> Long, remember: (Long) -> Unit): Boolean {
        val first = seen() != installed
        if (first) remember(installed)
        return first
    }

    /** True once for each provider after the app was installed or updated; false when that cannot be told. */
    fun firstSinceInstall(context: Context, provider: String): Boolean = try {
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        isFirst(installed, { prefs.getLong(provider, 0L) }) { prefs.edit().putLong(provider, it).apply() }
    } catch (e: Exception) {
        Log.w("WidgetUpdateMark", "Cannot read the install time", e)
        false
    }
}
