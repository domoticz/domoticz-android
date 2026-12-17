package nl.hnogames.domoticz.widgets

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.view.ContextThemeWrapper
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.theme.AppTheme
import nl.hnogames.domoticz.theme.ThemeManager
import com.google.android.material.R as M

/** Resolves the [WidgetPalette] from the app theme the user selected, at render time. */
object WidgetTheme {
    /**
     * The uiMode for [nightMode] (an AppCompatDelegate MODE_NIGHT_* value): fixed for NO and YES, the system's
     * [systemUiMode] for FOLLOW_SYSTEM. Only the night bits differ from [baseUiMode].
     */
    @JvmStatic
    fun uiModeFor(nightMode: Int, baseUiMode: Int, systemUiMode: Int): Int {
        val night = when (nightMode) {
            AppCompatDelegate.MODE_NIGHT_NO -> Configuration.UI_MODE_NIGHT_NO
            AppCompatDelegate.MODE_NIGHT_YES -> Configuration.UI_MODE_NIGHT_YES
            else -> systemUiMode and Configuration.UI_MODE_NIGHT_MASK
        }
        return (baseUiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
    }

    /** The application context in the selected theme and its night mode (dynamic colours for [AppTheme.DYNAMIC]). */
    @JvmStatic
    fun themedContext(context: Context): Context {
        val app = context.applicationContext
        val theme = ThemeManager.getCurrentTheme(app)
        val config = Configuration(app.resources.configuration)
        config.uiMode = uiModeFor(
            ThemeManager.nightModeFor(app, theme), config.uiMode, Resources.getSystem().configuration.uiMode
        )
        val themed = ContextThemeWrapper(app.createConfigurationContext(config), theme.styleRes)
        return if (theme == AppTheme.DYNAMIC) DynamicColors.wrapContextIfAvailable(themed) else themed
    }

    /** The fixed widget colours (resources): used for what the theme does not define. */
    @JvmStatic
    fun fallback(context: Context): WidgetPalette = WidgetPalette(
        surface = ContextCompat.getColor(context, R.color.widget_surface),
        onSurface = ContextCompat.getColor(context, R.color.widget_on_surface),
        onSurfaceVariant = ContextCompat.getColor(context, R.color.widget_on_surface_variant),
        tileOff = ContextCompat.getColor(context, R.color.widget_tonal_container),
        iconOff = ContextCompat.getColor(context, R.color.widget_on_surface_variant),
        tileOn = ContextCompat.getColor(context, R.color.widget_primary_container),
        iconOn = ContextCompat.getColor(context, R.color.widget_on_primary_container),
        levelFill = ContextCompat.getColor(context, R.color.widget_primary),
        levelTrack = ContextCompat.getColor(context, R.color.widget_tonal_container),
        notice = ContextCompat.getColor(context, R.color.widget_warning)
    )

    /** The palette of the selected app theme; the fixed colours when the theme cannot be read. */
    @JvmStatic
    fun palette(context: Context): WidgetPalette {
        val fallback = fallback(context)
        return try {
            val themed = themedContext(context)
            fun color(attr: Int): Int? = MaterialColors.getColorOrNull(themed, attr)
            WidgetPalette.select(
                WidgetPalette.Raw(
                    surfaceContainer = color(M.attr.colorSurfaceContainer),
                    surface = color(M.attr.colorSurface),
                    onSurface = color(M.attr.colorOnSurface),
                    onSurfaceVariant = color(M.attr.colorOnSurfaceVariant),
                    surfaceContainerHighest = color(M.attr.colorSurfaceContainerHighest),
                    secondaryContainer = color(M.attr.colorSecondaryContainer),
                    primaryContainer = color(M.attr.colorPrimaryContainer),
                    onPrimaryContainer = color(M.attr.colorOnPrimaryContainer),
                    primary = color(androidx.appcompat.R.attr.colorPrimary),
                    error = color(androidx.appcompat.R.attr.colorError)
                ),
                fallback
            )
        } catch (e: RuntimeException) {
            fallback
        }
    }
}
