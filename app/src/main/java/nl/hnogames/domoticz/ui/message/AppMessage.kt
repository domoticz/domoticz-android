package nl.hnogames.domoticz.ui.message

/** What a message is about; only its icon differs. */
enum class MessageKind { SUCCESS, INFO, ERROR, UNDO }

/** A short message to the user. */
class AppMessage @JvmOverloads constructor(
    val text: String?,
    val kind: MessageKind = MessageKind.INFO,
    val long: Boolean = false,
    val actionLabel: String? = null,
    val action: Runnable? = null,
    /** Two messages with the same key and text are one. */
    val key: String? = null,
    /** Stays until answered. */
    val sticky: Boolean = false,
    /** What is told instead when [text] may not be shown. */
    val generic: String? = null,
    /** A text of the app only, without names: it may be a toast while the locked app is not on screen. */
    val fixed: Boolean = false,
) {
    val hasAction: Boolean get() = action != null && !actionLabel.isNullOrEmpty()
}
