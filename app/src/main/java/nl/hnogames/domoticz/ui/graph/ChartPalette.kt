package nl.hnogames.domoticz.ui.graph

import android.content.Context
import com.google.android.material.color.MaterialColors

/**
 * The colours of a chart, read from the theme (so the 7 themes, Dynamic colour and light/dark each get their own): the first
 * three series use primary, tertiary and secondary, later ones fixed hues pulled towards primary by
 * [MaterialColors.harmonizeWithPrimary] (a tonal set per light and dark surface, see [hues]). [seriesColor] is stable per series
 * id, see [PaletteSlots]. Read again whenever the view is attached (the theme may have changed): use [from].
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

    /** The colour of the series [id]; [explicit] is a slot a compare view assigned ([ChartState.colorSlots]), else the stable slot of the id. */
    fun seriesColor(id: String, explicit: Int? = null): Int =
        colors[explicit?.coerceIn(0, colors.size - 1) ?: PaletteSlots.slot(id, colors.size)]

    companion object {
        private val LIGHT_HUES = intArrayOf(
            0xFF2E7D32.toInt(), 0xFF6A1B9A.toInt(), 0xFF5D4037.toInt(), 0xFFD84315.toInt(), 0xFF00838F.toInt(), 0xFF9A7400.toInt()
        )
        private val DARK_HUES = intArrayOf(
            0xFF81C784.toInt(), 0xFFCE93D8.toInt(), 0xFFBCAAA4.toInt(), 0xFFFF8A65.toInt(), 0xFF4DD0E1.toInt(), 0xFFFFD54F.toInt()
        )

        /** The fixed hues of a light or dark surface (tonal: darker on light, about tone 300 on dark), before they are pulled towards primary. */
        @JvmStatic
        fun hues(dark: Boolean): IntArray = (if (dark) DARK_HUES else LIGHT_HUES).copyOf()

        /** The palette of [context]'s theme; read again when the view is attached (the theme may have changed). */
        @JvmStatic
        fun from(context: Context): ChartPalette {
            val surface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, 0xFFFFFBFE.toInt())
            return ChartPalette(
                MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4.toInt()),
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorTertiary, 0xFF7D5260.toInt()),
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondary, 0xFF625B71.toInt()),
                MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, 0xFFB3261E.toInt()),
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt()),
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0.toInt()),
                surface,
                hues(!MaterialColors.isColorLight(surface)).map { MaterialColors.harmonizeWithPrimary(context, it) }.toIntArray()
            )
        }
    }
}
