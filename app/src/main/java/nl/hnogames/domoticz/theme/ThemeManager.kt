package nl.hnogames.domoticz.theme

import android.app.Activity
import android.content.Context
import android.graphics.drawable.ColorDrawable
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager

/**
 * Stores and applies the user selected [AppTheme].
 *
 * Replaces the Scoop library and deliberately keeps its SharedPreferences keys and value formats
 * (int theme index, int night mode) so stored settings and settings export/import keep working.
 */
object ThemeManager {
    private const val KEY_THEME = "com.ftinc.scoop.preference.FLAVOR_KEY"
    private const val KEY_NIGHT_MODE = "com.ftinc.scoop.preference.DAY_NIGHT_KEY"

    private fun prefs(context: Context) =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    @JvmStatic
    fun getCurrentTheme(context: Context): AppTheme =
        AppTheme.fromIndex(prefs(context).getInt(KEY_THEME, AppTheme.DEFAULT.index))

    @JvmStatic
    fun setTheme(context: Context, theme: AppTheme) {
        prefs(context).edit().putInt(KEY_THEME, theme.index).apply()
    }

    /** One of the AppCompatDelegate.MODE_NIGHT_* values; defaults to MODE_NIGHT_FOLLOW_SYSTEM (-1). */
    @JvmStatic
    fun getNightMode(context: Context): Int =
        prefs(context).getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    @JvmStatic
    fun setNightMode(context: Context, mode: Int) {
        prefs(context).edit().putInt(KEY_NIGHT_MODE, mode).apply()
    }

    /**
     * Applies the selected theme to [activity]; call before setContentView.
     * Does nothing for [AppTheme.DEFAULT] (the manifest theme stays in effect).
     */
    @JvmStatic
    fun apply(activity: Activity) {
        val theme = getCurrentTheme(activity)
        if (theme == AppTheme.DEFAULT) return
        if (theme.isDayNight) {
            AppCompatDelegate.setDefaultNightMode(getNightMode(activity))
        }
        activity.setTheme(theme.styleRes)
        // Kept from Scoop for now: paint the window with the theme's colorBackground.
        val attrs = activity.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground))
        val background = attrs.getColor(0, 0)
        attrs.recycle()
        activity.window.setBackgroundDrawable(ColorDrawable(background))
    }
}
