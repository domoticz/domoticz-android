package nl.hnogames.domoticz.theme

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.preference.PreferenceManager
import com.google.android.material.color.DynamicColors
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.ui.device.DeviceColors
import nl.hnogames.domoticz.widgets.WidgetUpdateHelper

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
    fun getCurrentTheme(context: Context): AppTheme = currentTheme(prefs(context))

    internal fun currentTheme(prefs: SharedPreferences): AppTheme {
        val stored = AppTheme.fromIndex(prefs.getInt(KEY_THEME, AppTheme.DEFAULT.index))
        val theme = themeFor(stored, EntitlementRepository.isPaused())
        // A stored dynamic theme (restore/import from another device) falls back to the default on unsupported devices.
        return if (theme.isAvailable()) theme else AppTheme.DEFAULT
    }

    /** A chosen theme is premium: the default is shown while premium has ended, and the choice stays stored. */
    internal fun themeFor(stored: AppTheme, paused: Boolean): AppTheme = if (paused) AppTheme.DEFAULT else stored

    @JvmStatic
    @JvmOverloads
    fun setTheme(context: Context, theme: AppTheme, applyNightMode: Boolean = true) {
        prefs(context).edit().putInt(KEY_THEME, theme.index).apply()
        DeviceColors.clear()
        WidgetUpdateHelper.redrawNow(context)
        // With applyNightMode = false the caller restarts the UI itself; the night mode is then
        // picked up by [apply] in the next activity, so a theme switch causes exactly one restart.
        if (applyNightMode) applyNightMode(context)
    }

    /**
     * The stored user choice for [AppTheme.MAIN]: MODE_NIGHT_NO, MODE_NIGHT_YES or MODE_NIGHT_FOLLOW_SYSTEM (default).
     * The legacy time-based "Auto" value (and any other unknown value) maps to MODE_NIGHT_FOLLOW_SYSTEM.
     */
    @JvmStatic
    fun getNightMode(context: Context): Int =
        when (val mode = prefs(context).getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)) {
            AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES -> mode
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }

    @JvmStatic
    fun setNightMode(context: Context, mode: Int) {
        prefs(context).edit().putInt(KEY_NIGHT_MODE, mode).apply()
        DeviceColors.clear()
        WidgetUpdateHelper.redrawNow(context)
    }

    /** The night mode a theme runs in: the fixed themes force light/dark, [AppTheme.MAIN] uses the stored choice. */
    @JvmStatic
    fun nightModeFor(context: Context, theme: AppTheme): Int = when (theme) {
        AppTheme.DEFAULT, AppTheme.ALT3 -> AppCompatDelegate.MODE_NIGHT_NO
        AppTheme.ALT1, AppTheme.ALT2, AppTheme.ALT4, AppTheme.ALT5 -> AppCompatDelegate.MODE_NIGHT_YES
        AppTheme.MAIN, AppTheme.DYNAMIC -> getNightMode(context)
    }

    /** Sets the process-wide default night mode for the current theme; call from Application.onCreate and after a change. */
    @JvmStatic
    fun applyNightMode(context: Context) {
        AppCompatDelegate.setDefaultNightMode(nightModeFor(context, getCurrentTheme(context)))
    }

    /**
     * Applies the selected theme to [activity]; call before setContentView.
     * The manifest theme is only the launch theme, so the selected theme (also [AppTheme.DEFAULT]) is always set here.
     */
    @JvmStatic
    fun apply(activity: Activity) {
        val theme = getCurrentTheme(activity)
        // Only touches the process-wide mode when it differs, so it never recreates needlessly.
        val nightMode = nightModeFor(activity, theme)
        if (AppCompatDelegate.getDefaultNightMode() != nightMode) AppCompatDelegate.setDefaultNightMode(nightMode)
        activity.setTheme(theme.styleRes)
        if (theme == AppTheme.DYNAMIC) DynamicColors.applyToActivityIfAvailable(activity)
        updateSplashScreenTheme(activity, theme)
        // Kept from Scoop for now: paint the window with the theme's colorBackground.
        val attrs = activity.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground))
        val background = attrs.getColor(0, 0)
        attrs.recycle()
        activity.window.setBackgroundDrawable(ColorDrawable(background))
    }

    /**
     * Makes the status bar icons follow the luminance of the toolbar colour (dark icons on a light toolbar);
     * call after EdgeToEdge.enable, which otherwise picks the icons from the night mode only.
     */
    @JvmStatic
    fun updateStatusBarContrast(activity: Activity) {
        val attrs = activity.obtainStyledAttributes(intArrayOf(R.attr.toolbarBackground))
        val color = attrs.getColorStateList(0)?.defaultColor
        attrs.recycle()
        if (color == null) return
        val window = activity.window
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
            ColorUtils.calculateLuminance(color) > 0.5
    }

    private var splashThemeIndex = -1

    /**
     * Android 13+: the splash screen of the next cold start uses the selected theme's window background
     * (instead of the neutral launch theme), so dark theme users do not get a light splash.
     * Only calls the system once per process and theme change.
     */
    private fun updateSplashScreenTheme(activity: Activity, theme: AppTheme) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || splashThemeIndex == theme.index) return
        splashThemeIndex = theme.index
        try {
            activity.splashScreen.setSplashScreenTheme(theme.splashStyleRes)
        } catch (ignored: RuntimeException) {
            // Best effort only.
        }
    }
}
