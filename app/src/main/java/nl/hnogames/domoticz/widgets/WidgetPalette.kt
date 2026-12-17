package nl.hnogames.domoticz.widgets

import androidx.annotation.ColorInt

/**
 * The colours of one widget render. Built from the app theme at render time; the fixed widget colour resources are the
 * fallback for every colour the theme does not define.
 */
data class WidgetPalette(
    @ColorInt val surface: Int,
    @ColorInt val onSurface: Int,
    @ColorInt val onSurfaceVariant: Int,
    @ColorInt val tileOff: Int,
    @ColorInt val iconOff: Int,
    @ColorInt val tileOn: Int,
    @ColorInt val iconOn: Int,
    @ColorInt val levelFill: Int,
    @ColorInt val levelTrack: Int,
    @ColorInt val notice: Int
) {
    @ColorInt
    fun tile(isOn: Boolean): Int = if (isOn) tileOn else tileOff

    @ColorInt
    fun icon(isOn: Boolean): Int = if (isOn) iconOn else iconOff

    /** The theme colours as read from the app theme; null where the theme does not define the attribute. */
    class Raw(
        val surfaceContainer: Int? = null,
        val surface: Int? = null,
        val onSurface: Int? = null,
        val onSurfaceVariant: Int? = null,
        val surfaceContainerHighest: Int? = null,
        val secondaryContainer: Int? = null,
        val primaryContainer: Int? = null,
        val onPrimaryContainer: Int? = null,
        val primary: Int? = null,
        val error: Int? = null
    )

    companion object {
        /**
         * Picks the widget colours: background colorSurfaceContainer else colorSurface; tile off
         * colorSurfaceContainerHighest else colorSecondaryContainer; tile on colorPrimaryContainer with icon
         * colorOnPrimaryContainer; level bar colorPrimary on the off tile colour; notice colorError. Anything the
         * theme lacks comes from [fallback].
         */
        @JvmStatic
        fun select(raw: Raw, fallback: WidgetPalette): WidgetPalette {
            val tileOff = raw.surfaceContainerHighest ?: raw.secondaryContainer ?: fallback.tileOff
            return WidgetPalette(
                surface = raw.surfaceContainer ?: raw.surface ?: fallback.surface,
                onSurface = raw.onSurface ?: fallback.onSurface,
                onSurfaceVariant = raw.onSurfaceVariant ?: fallback.onSurfaceVariant,
                tileOff = tileOff,
                iconOff = raw.onSurfaceVariant ?: fallback.iconOff,
                tileOn = raw.primaryContainer ?: fallback.tileOn,
                iconOn = raw.onPrimaryContainer ?: fallback.iconOn,
                levelFill = raw.primary ?: fallback.levelFill,
                levelTrack = raw.surfaceContainerHighest ?: raw.secondaryContainer ?: fallback.levelTrack,
                notice = raw.error ?: fallback.notice
            )
        }
    }
}
