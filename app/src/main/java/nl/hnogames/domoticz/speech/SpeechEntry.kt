package nl.hnogames.domoticz.speech

/** Pure: when the speech entry (the mic in the toolbar) shows. */
object SpeechEntry {
    /** Speech is on, and there is something to say: a saved phrase, or the built-in commands. */
    @JvmStatic
    fun menuVisible(speechEnabled: Boolean, savedCount: Int, templatesEnabled: Boolean): Boolean =
        speechEnabled && (savedCount > 0 || templatesEnabled)
}
