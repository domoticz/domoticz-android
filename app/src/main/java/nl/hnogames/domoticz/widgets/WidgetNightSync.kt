package nl.hnogames.domoticz.widgets

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.util.Log
import androidx.preference.PreferenceManager
import java.util.concurrent.Executors

/**
 * The widget colours are baked in when a widget is drawn, so with a night mode that follows the system (themes MAIN
 * and DYNAMIC) a system dark/light switch leaves them stale until the next refresh. This remembers the system night
 * bits of the last redraw and redraws the widgets from the cache when they differ. Cheap: the common case reads
 * one preference, and all of it runs off the main thread.
 */
object WidgetNightSync {
    private const val TAG = "WidgetNightSync"
    private const val KEY_LAST_NIGHT = "widget_last_system_night"

    /** No redraw recorded yet. */
    const val UNKNOWN = -1

    private val executor by lazy { Executors.newSingleThreadExecutor { Thread(it, "WidgetNightSync") } }

    /** The night bits of [uiMode] (UI_MODE_NIGHT_NO, _YES or _UNDEFINED). */
    @JvmStatic
    fun nightBits(uiMode: Int): Int = uiMode and Configuration.UI_MODE_NIGHT_MASK

    /** Pure: must the widgets be redrawn, given the night bits of the last redraw ([last]) and now ([current])? */
    @JvmStatic
    fun needsRedraw(last: Int, current: Int): Boolean = last == UNKNOWN || last != current

    /** The system configuration changed (Application.onConfigurationChanged) or the app came to the front. */
    @JvmStatic
    @JvmOverloads
    fun onSystemUiMode(context: Context, uiMode: Int = Resources.getSystem().configuration.uiMode) {
        val app = context.applicationContext
        val current = nightBits(uiMode)
        executor.execute {
            try {
                val prefs = PreferenceManager.getDefaultSharedPreferences(app)
                if (!needsRedraw(prefs.getInt(KEY_LAST_NIGHT, UNKNOWN), current)) return@execute
                Log.d(TAG, "System night mode is now $current: redrawing the widgets")
                WidgetUpdateHelper.redrawNow(app)
                // remembered only after the redraw went through: a throw leaves it to be retried
                prefs.edit().putInt(KEY_LAST_NIGHT, current).apply()
            } catch (e: Exception) {
                Log.w(TAG, "Redrawing after a system night mode change failed", e)
            }
        }
    }
}
