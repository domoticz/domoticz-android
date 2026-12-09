package nl.hnogames.domoticz.ui.device

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes

/**
 * Text a [DeviceUiModel] wants to show, kept free of Context so the mapper runs on the plain JVM.
 * Resolve it with `UiText.resolve(context)` (see UiTextResolver.kt).
 */
sealed interface UiText {
    /** Text that is shown as is. */
    data class Raw(val text: String) : UiText

    /** A string resource with format arguments. */
    data class Res(@StringRes val id: Int, val args: List<Any>) : UiText {
        constructor(@StringRes id: Int, vararg args: Any) : this(id, args.toList())
    }

    /** "label: value". */
    data class Labeled(val label: UiText, val value: UiText) : UiText

    /** Parts joined with a separator. */
    data class Join(val parts: List<UiText>, val separator: String) : UiText

    /** [raw] looked up in the string array [keysRes] and shown as the same position in [namesRes]; unknown values show as is. */
    data class ArrayMapped(@ArrayRes val keysRes: Int, @ArrayRes val namesRes: Int, val raw: String) : UiText
}
