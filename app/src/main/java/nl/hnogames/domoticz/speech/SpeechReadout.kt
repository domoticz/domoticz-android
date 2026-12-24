package nl.hnogames.domoticz.speech

/** An answer as it is heard, from the app's speech or a screen reader: an old value's [age] belongs to it. */
fun answerSpoken(text: String, age: String?): String = listOfNotNull(text, age).joinToString(". ")

/**
 * Reads each message out once. A message counts as [said] only when it was handed to a ready speaker, so one that was
 * still waiting when the screen was rebuilt is read by the next one.
 */
class SpeechReadout(private val said: () -> String?, private val markSaid: (String) -> Unit) {
    private var pending: String? = null
    private var talk: ((String) -> Unit)? = null

    fun offer(message: String) {
        if (said() == message) return
        pending = message
        flush()
    }

    /** The speaker can be used from now on. */
    fun ready(talk: (String) -> Unit) {
        this.talk = talk
        flush()
    }

    private fun flush() {
        val speak = talk ?: return
        val message = pending ?: return
        pending = null
        markSaid(message)
        speak(message)
    }
}
