package nl.hnogames.domoticz.ui.graph

import android.content.Context
import android.view.View
import com.google.android.material.color.MaterialColors

/**
 * The colours of a chart, read from the theme (so the 7 themes, Dynamic colour and light/dark each get their own): the first
 * three series use primary, tertiary and secondary, later ones fixed hues pulled towards primary by
 * [MaterialColors.harmonizeWithPrimary]. [seriesColor] is stable per series id, see [PaletteSlots]. Read again whenever the
 * view is attached (the theme may have changed): use [from].
 */
class ChartPalette(
    val primary: Int,
    val tertiary: Int,
    val secondary: Int,
    val error: Int,
    val label: Int,
    val grid: Int,
    val surface: Int,
    private val hues: IntArray
) {
    private val colors = intArrayOf(primary, tertiary, secondary) + hues

    /** The colour of the series [id]. */
    fun seriesColor(id: String): Int = colors[PaletteSlots.slot(id, colors.size)]

    companion object {
        private val HUES = intArrayOf(
            0xFF2E7D32.toInt(), 0xFFF9A825.toInt(), 0xFF6A1B9A.toInt(), 0xFF00838F.toInt(), 0xFFD84315.toInt(), 0xFF5D4037.toInt()
        )

        /** The palette of the theme of [view] (the view overload also follows theme overlays of the view's parents). */
        @JvmStatic
        fun from(view: View): ChartPalette = ChartPalette(
            MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4.toInt()),
            MaterialColors.getColor(view, com.google.android.material.R.attr.colorTertiary, 0xFF7D5260.toInt()),
            MaterialColors.getColor(view, com.google.android.material.R.attr.colorSecondary, 0xFF625B71.toInt()),
            MaterialColors.getColor(view, androidx.appcompat.R.attr.colorError, 0xFFB3261E.toInt()),
            MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt()),
            MaterialColors.getColor(view, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0.toInt()),
            MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurface, 0xFFFFFBFE.toInt()),
            HUES.map { MaterialColors.harmonizeWithPrimary(view.context, it) }.toIntArray()
        )

        /** The palette of [context]'s theme, for drawing without a view (sharing, the widget). */
        @JvmStatic
        fun from(context: Context): ChartPalette = ChartPalette(
            MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4.toInt()),
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorTertiary, 0xFF7D5260.toInt()),
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondary, 0xFF625B71.toInt()),
            MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, 0xFFB3261E.toInt()),
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt()),
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0.toInt()),
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, 0xFFFFFBFE.toInt()),
            HUES.map { MaterialColors.harmonizeWithPrimary(context, it) }.toIntArray()
        )
    }
}
