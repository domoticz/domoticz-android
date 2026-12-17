package nl.hnogames.domoticz.widgets

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import nl.hnogames.domoticz.R

/** The buttons a bucket shows next to the icon (see [WidgetLayoutSpec.controls]). */
enum class WidgetControls {
    /** No button: the icon container still toggles (or opens the app). */
    NONE,

    /** One tonal pill that toggles. */
    TOGGLE,

    /** One tonal pill that stops a blind (the icon container toggles up/down). */
    STOP,

    /** Open, stop and close buttons. */
    BLIND_ROW
}

/** Where a bucket shows the stale / offline / command notice. */
enum class WidgetNoticeMode {
    /** A small dot; no room for a line. */
    DOT,

    /** A text line below the status. */
    LINE
}

/** The texts a bucket shows below the status, and whether its notice dot is lit. */
data class WidgetLines(val notice: String?, val extra: String?, val dot: Boolean)

/** The drawables and colours of one state; the icon container and the pill are tinted when the device is on. */
enum class WidgetTone(
    @DrawableRes val container: Int,
    @DrawableRes val pill: Int,
    @ColorRes val iconColor: Int
) {
    ON(R.drawable.widget_icon_background_on, R.drawable.widget_pill_on, R.color.widget_on_primary_container),
    OFF(R.drawable.widget_icon_background, R.drawable.widget_pill_off, R.color.widget_on_surface_variant);

    companion object {
        @JvmStatic
        fun of(isOn: Boolean): WidgetTone = if (isOn) ON else OFF
    }
}

/** What each [WidgetSizing.Layout] shows. Pure, so the per-bucket decisions are unit tested. */
object WidgetLayoutSpec {
    /** Narrowest width (dp) of a bucket that shows open, stop and close side by side. */
    const val BLIND_ROW_MIN_WIDTH_DP = 140

    @JvmStatic
    fun controls(layout: WidgetSizing.Layout, kind: WidgetButtonKind, needsApp: Boolean, widthDp: Int): WidgetControls {
        if (needsApp || layout == WidgetSizing.Layout.TINY) return WidgetControls.NONE
        return when (kind) {
            WidgetButtonKind.NONE -> WidgetControls.NONE
            WidgetButtonKind.SINGLE, WidgetButtonKind.ON_OFF -> WidgetControls.TOGGLE
            WidgetButtonKind.BLIND_STOP ->
                // three buttons of 40dp need a wide detailed bucket; everywhere else one stop pill (the icon toggles)
                if (layout == WidgetSizing.Layout.DETAILED && widthDp >= BLIND_ROW_MIN_WIDTH_DP) WidgetControls.BLIND_ROW
                else WidgetControls.STOP
        }
    }

    @JvmStatic
    fun noticeMode(layout: WidgetSizing.Layout): WidgetNoticeMode =
        if (layout == WidgetSizing.Layout.TINY || layout == WidgetSizing.Layout.COMPACT) WidgetNoticeMode.DOT
        else WidgetNoticeMode.LINE

    /**
     * Tiny and compact only light a dot when there is a [notice] or [footer] (stale, offline). Medium and standard
     * have one line: the notice and footer when there are any, else the device's [extra]. Detailed has both.
     */
    @JvmStatic
    fun lines(layout: WidgetSizing.Layout, notice: String?, footer: String?, extra: String?): WidgetLines {
        val warning = listOfNotNull(notice, footer).joinToString(" • ").ifEmpty { null }
        val data = extra?.ifEmpty { null }
        return when (layout) {
            WidgetSizing.Layout.TINY, WidgetSizing.Layout.COMPACT -> WidgetLines(null, null, warning != null)
            WidgetSizing.Layout.DETAILED -> WidgetLines(warning, data, false)
            // one line: the warning when there is one, else the data
            else -> if (warning != null) WidgetLines(warning, null, false) else WidgetLines(null, data, false)
        }
    }
}
