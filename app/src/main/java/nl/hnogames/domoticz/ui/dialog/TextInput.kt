package nl.hnogames.domoticz.ui.dialog

/** Pure rule of the text dialog: whether the typed text may be confirmed. */
object TextInput {
    @JvmStatic
    fun isAcceptable(text: CharSequence?, requireNonBlank: Boolean): Boolean = !requireNonBlank || !text.isNullOrBlank()
}
