package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo

/** Pure helpers of the capture mode of the speech sheet: a new voice command is recorded, not matched. */
object SpeechCapture {
    /** The first alternative that is not blank once normalised; "" when there is none. */
    @JvmStatic
    fun phrase(alternatives: List<String?>?, normalize: (String?) -> String): String =
        alternatives.orEmpty().map { normalize(it) }.firstOrNull { it.isNotEmpty() }.orEmpty()

    /** True when the normalised id or name of a stored command equals the phrase. */
    @JvmStatic
    fun exists(phrase: String?, list: List<SpeechInfo>?, normalize: (String?) -> String): Boolean {
        val p = normalize(phrase)
        if (p.isEmpty()) return false
        return list.orEmpty().any { normalize(it.id) == p || normalize(it.name) == p }
    }
}
