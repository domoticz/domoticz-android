package nl.hnogames.domoticz.ui.device.color

import androidx.lifecycle.SavedStateHandle

/**
 * What a colour sheet keeps over a rotation or a rebuilt process (in the [SavedStateHandle] of its ViewModel): the
 * selected tab, the brightness and the staged colour of a protected lamp, and whether the passcode prompt of Set is
 * open. The passcode itself is never kept. Pure, tested on the JVM.
 */
class ColorLightState(private val state: SavedStateHandle) {
    /** The selected tab of a light with colour and white (true: White); null until chosen. */
    var whiteTab: Boolean?
        get() = state.get<Boolean>(KEY_WHITE)
        set(value) {
            state[KEY_WHITE] = value
        }

    /** The brightness chosen on the slider (percent); null until chosen. */
    var brightness: Int?
        get() = state.get<Int>(KEY_BRIGHTNESS)
        set(value) {
            state[KEY_BRIGHTNESS] = value
        }

    /** True while the passcode prompt of Set is open: a rebuilt sheet asks again. */
    var askingPasscode: Boolean
        get() = state.get<Boolean>(KEY_ASKING) ?: false
        set(value) {
            state[KEY_ASKING] = value
        }

    /** The colour a protected lamp has staged for Set; null when none was chosen. */
    var staged: ColorValue?
        get() = when (state.get<Int>(KEY_STAGED_KIND)) {
            KIND_KELVIN -> ColorValue.Kelvin(state.get<Int>(KEY_STAGED) ?: 0)
            KIND_RGB -> ColorValue.Rgb(state.get<Int>(KEY_STAGED) ?: 0)
            else -> null
        }
        set(value) {
            when (value) {
                is ColorValue.Kelvin -> {
                    state[KEY_STAGED_KIND] = KIND_KELVIN
                    state[KEY_STAGED] = value.value
                }
                is ColorValue.Rgb -> {
                    state[KEY_STAGED_KIND] = KIND_RGB
                    state[KEY_STAGED] = value.argb
                }
                null -> {
                    state[KEY_STAGED_KIND] = KIND_NONE
                    state[KEY_STAGED] = 0
                }
            }
        }

    companion object {
        const val KEY_WHITE = "white"
        const val KEY_BRIGHTNESS = "brightness"
        const val KEY_ASKING = "askingPasscode"
        const val KEY_STAGED_KIND = "stagedKind"
        const val KEY_STAGED = "staged"
        private const val KIND_NONE = 0
        private const val KIND_KELVIN = 1
        private const val KIND_RGB = 2
    }
}
