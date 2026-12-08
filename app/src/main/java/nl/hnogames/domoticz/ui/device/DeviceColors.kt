package nl.hnogames.domoticz.ui.device

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.theme.ThemeManager

/** The colour roles a device card can take. [NEUTRAL] is the theme's primary container. */
enum class DeviceHue(@AttrRes internal val containerAttr: Int, @AttrRes internal val onContainerAttr: Int, internal val harmonize: Boolean) {
    LIGHT(R.attr.dzLightContainer, R.attr.dzOnLightContainer, true),
    HEAT(R.attr.dzHeatContainer, R.attr.dzOnHeatContainer, true),
    COOL(R.attr.dzCoolContainer, R.attr.dzOnCoolContainer, true),
    WATER(R.attr.dzWaterContainer, R.attr.dzOnWaterContainer, true),
    OK(R.attr.dzOkContainer, R.attr.dzOnOkContainer, true),
    ALERT(R.attr.dzAlertContainer, R.attr.dzOnAlertContainer, false),
    NEUTRAL(com.google.android.material.R.attr.colorPrimaryContainer, com.google.android.material.R.attr.colorOnPrimaryContainer, false)
}

/** A container fill and the colour for content drawn on it. */
data class DeviceColorPair(@ColorInt val container: Int, @ColorInt val onContainer: Int)

/**
 * Device hue colours resolved from the theme attributes and (for the 5 category hues) harmonized with the
 * theme's primary colour. Results are cached per theme, night mode and primary colour; call [clear] when the
 * theme or dynamic colours change.
 */
object DeviceColors {
    private val cache = HashMap<String, Array<DeviceColorPair?>>()

    @JvmStatic
    fun of(context: Context, hue: DeviceHue): DeviceColorPair {
        val pairs = cache.getOrPut(cacheKey(context)) { arrayOfNulls(DeviceHue.entries.size) }
        pairs[hue.ordinal]?.let { return it }
        var container = MaterialColors.getColor(context, hue.containerAttr, 0)
        val onContainer = MaterialColors.getColor(context, hue.onContainerAttr, 0)
        if (hue.harmonize) container = MaterialColors.harmonizeWithPrimary(context, container)
        return DeviceColorPair(container, onContainer).also { pairs[hue.ordinal] = it }
    }

    /**
     * Fill and text for a lamp with an arbitrary RGB colour: the colour at 35% alpha over the card surface, with
     * onSurface as text unless that is hard to read on the fill, then white or black by luminance.
     */
    @JvmStatic
    fun forRgb(context: Context, @ColorInt color: Int): DeviceColorPair {
        val surface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, 0)
        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0)
        val fill = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(color, FILL_ALPHA), surface)
        val text = when {
            ColorUtils.calculateContrast(onSurface, fill) >= MIN_CONTRAST -> onSurface
            ColorUtils.calculateLuminance(fill) > 0.5 -> 0xFF000000.toInt()
            else -> 0xFFFFFFFF.toInt()
        }
        return DeviceColorPair(fill, text)
    }

    @JvmStatic
    fun clear() = cache.clear()

    private fun cacheKey(context: Context): String {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
        return "${ThemeManager.getCurrentTheme(context).index}/$night/$primary"
    }

    private const val FILL_ALPHA = 89 // 35%
    private const val MIN_CONTRAST = 4.5
}
