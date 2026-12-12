package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticzapi.DomoticzValues

/**
 * What a colour light takes: [RGB] a colour, [WW] a white temperature (kelvin 0..100), [RGBWW] both. Which mode a
 * subType gets is what the colour dialogs chose before: a subType with RGB and WW in it is [RGBWW], one that starts with
 * WW is [WW], any other is [RGB]. A colour light itself is a subType that starts with RGB or WW (see DeviceUiMapper).
 */
enum class ColorLightMode(val hasPalette: Boolean, val hasKelvin: Boolean) {
    RGB(true, false),
    WW(false, true),
    RGBWW(true, true);

    companion object {
        private const val NAME_RGB = DomoticzValues.Device.SubType.Name.RGB
        private const val NAME_WW = DomoticzValues.Device.SubType.Name.WW

        @JvmStatic
        fun of(subType: String?): ColorLightMode {
            val sub = subType.orEmpty()
            return when {
                sub.contains(NAME_WW) && sub.contains(NAME_RGB) -> RGBWW
                sub.startsWith(NAME_WW) -> WW
                else -> RGB
            }
        }
    }
}
