package nl.hnogames.domoticz.theme

import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import com.google.android.material.color.DynamicColors
import nl.hnogames.domoticz.R

/**
 * The selectable app themes.
 *
 * [index] is the value persisted in the default SharedPreferences (it is the same index the
 * former Scoop library used), so never reorder or renumber entries: only ever append new ones.
 */
enum class AppTheme(
    val index: Int,
    @StyleRes val styleRes: Int,
    @StringRes val nameRes: Int,
    val isDayNight: Boolean = false,
    /** Theme the system uses for the next cold-start splash screen; the dynamic theme falls back to the launch theme. */
    @StyleRes val splashStyleRes: Int = styleRes
) {
    DEFAULT(0, R.style.AppThemeDefault, R.string.theme_default),
    MAIN(1, R.style.AppThemeMain, R.string.theme_daynight, isDayNight = true),
    ALT1(2, R.style.AppThemeAlt1Main, R.string.theme_orange),
    ALT2(3, R.style.AppThemeAlt2Main, R.string.theme_pink),
    ALT3(4, R.style.AppThemeAlt3Main, R.string.theme_blue),
    ALT4(5, R.style.AppThemeAlt4Main, R.string.theme_green),
    ALT5(6, R.style.AppThemeAlt5Main, R.string.theme_dark_blue),
    DYNAMIC(7, R.style.AppThemeDynamic, R.string.theme_dynamic, isDayNight = true, splashStyleRes = R.style.AppTheme_Launch);

    /** False for [DYNAMIC] on devices without dynamic colours (below Android 12 or unsupported by the OEM). */
    fun isAvailable(): Boolean = this != DYNAMIC || DynamicColors.isDynamicColorAvailable()

    companion object {
        /** Returns the theme stored under [index], or [DEFAULT] when the index is unknown. */
        @JvmStatic
        fun fromIndex(index: Int): AppTheme = entries.firstOrNull { it.index == index } ?: DEFAULT

        /** The themes the picker offers on this device. */
        @JvmStatic
        fun available(): List<AppTheme> = entries.filter { it.isAvailable() }
    }
}
