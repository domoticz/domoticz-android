package nl.hnogames.domoticz.ui.device.color

/** The colours offered before the user has set any: six hues for a palette, cool, neutral and warm white for kelvin. */
object ColorPresets {
    private const val OPAQUE = 0xFF000000.toInt()

    private val HUES = listOf(0xFF0000, 0xFF8800, 0xFFFF00, 0x00FF00, 0x0000FF, 0x8000FF).map { ColorValue.Rgb(OPAQUE or it) }
    private val WHITES = listOf(10, 50, 90).map { ColorValue.Kelvin(it) }

    fun defaults(mode: ColorLightMode): List<ColorValue> =
        (if (mode.hasPalette) HUES else emptyList()) + (if (mode.hasKelvin) WHITES else emptyList())

    /** The recents of [mode] (newest first), or the presets when there are none for it. */
    fun chips(recents: List<ColorValue>, mode: ColorLightMode): List<ColorValue> =
        RecentColors.forMode(recents, mode).ifEmpty { defaults(mode) }
}
