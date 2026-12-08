package nl.hnogames.domoticz.ui.device

import android.content.Context
import android.content.res.Configuration
import android.util.Log
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R
import java.util.concurrent.ConcurrentHashMap

/** The colour roles a device card can take. [NEUTRAL] is the theme's primary container. */
enum class DeviceHue(@AttrRes internal val containerAttr: Int, @AttrRes internal val onContainerAttr: Int, internal val harmonize: Boolean) {
    LIGHT(R.attr.dzLightContainer, R.attr.dzOnLightContainer, false),
    HEAT(R.attr.dzHeatContainer, R.attr.dzOnHeatContainer, false),
    COOL(R.attr.dzCoolContainer, R.attr.dzOnCoolContainer, true),
    WATER(R.attr.dzWaterContainer, R.attr.dzOnWaterContainer, true),
    OK(R.attr.dzOkContainer, R.attr.dzOnOkContainer, true),
    ALERT(R.attr.dzAlertContainer, R.attr.dzOnAlertContainer, false),
    NEUTRAL(com.google.android.material.R.attr.colorPrimaryContainer, com.google.android.material.R.attr.colorOnPrimaryContainer, false)
}

/** A container fill and the colour for content drawn on it. */
data class DeviceColorPair(@ColorInt val container: Int, @ColorInt val onContainer: Int)

/**
 * Device hue colours resolved from the theme attributes and (only COOL, WATER and OK) harmonized with the
 * theme's primary colour. LIGHT (amber) and HEAT stay unharmonized: harmonizing pulls amber toward the primary's hue and makes it
 * look like heat. Results are cached per theme, night mode and primary colour; call [clear] when the
 * theme or dynamic colours change.
 */
object DeviceColors {
    private const val TAG = "DeviceColors"
    private const val UNSET = 0x00FF00FF // sentinel with alpha 0, never a real theme colour
    private val cache = ConcurrentHashMap<String, Array<DeviceColorPair?>>()

    @JvmStatic
    fun of(context: Context, hue: DeviceHue): DeviceColorPair {
        val pairs = cache.getOrPut(cacheKey(context)) { arrayOfNulls(DeviceHue.entries.size) }
        pairs[hue.ordinal]?.let { return it }
        var container = resolve(context, hue.containerAttr)
        val onContainer = resolve(context, hue.onContainerAttr)
        if (hue.harmonize) container = MaterialColors.harmonizeWithPrimary(context, container)
        return DeviceColorPair(container, onContainer).also { pairs[hue.ordinal] = it }
    }

    /**
     * Fill and text for a lamp with an arbitrary RGB colour: the colour at 35% alpha over the card surface, with
     * onSurface as text unless that is hard to read on the fill, then whichever of black or white has the
     * higher contrast. "Hard to read" means a contrast below 4.5:1 between onSurface and the composited fill. The alpha of [color] is discarded (the fill always uses a fixed 35%).
     */
    @JvmStatic
    fun forRgb(context: Context, @ColorInt color: Int): DeviceColorPair {
        val surface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, 0)
        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0)
        val fill = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(color, FILL_ALPHA), surface)
        val text = when {
            ColorUtils.calculateContrast(onSurface, fill) >= MIN_CONTRAST -> onSurface
            ColorUtils.calculateContrast(0xFF000000.toInt(), fill) >= ColorUtils.calculateContrast(0xFFFFFFFF.toInt(), fill) -> 0xFF000000.toInt()
            else -> 0xFFFFFFFF.toInt()
        }
        return DeviceColorPair(fill, text)
    }

    private fun resolve(context: Context, @AttrRes attr: Int): Int {
        val color = MaterialColors.getColor(context, attr, UNSET)
        if (color != UNSET) return color
        Log.w(TAG, "Theme attribute ${context.resources.getResourceName(attr)} is not set in this theme, using transparent")
        return 0
    }

    @JvmStatic
    fun clear() = cache.clear()

    private fun cacheKey(context: Context): String {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
        val light = MaterialColors.getColor(context, R.attr.dzLightContainer, 0)
        return "$night/$primary/$light"
    }

    private const val FILL_ALPHA = 89 // 35%
    private const val MIN_CONTRAST = 4.5
}
