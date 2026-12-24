package nl.hnogames.domoticz.speech

import java.util.Locale

/**
 * Pure: the key a saved phrase is known by to routines and the run log. It is the normalized phrase of the display
 * language; a key made under another language stays the phrase's key while a routine uses it, so that a language
 * change (Turkish and Lithuanian lower case differently) does not lose the routine of a phrase.
 */
object SpeechPhraseKey {
    /** Every way lower casing differs between languages: the default rules, Turkish (and Azeri) and Lithuanian. */
    private val others by lazy { listOf(Locale.ROOT, Locale("tr"), Locale("lt")).map { SpeechMatcher("", "", it)::normalize } }

    /** [routineKeys] gives the keys routines use; it is only asked when the languages disagree on [id]. */
    fun of(id: String?, normalize: (String?) -> String, routineKeys: () -> Set<String>): String? {
        if (id == null) return null
        val own = normalize(id)
        val variants = others.map { it(id) }.filter { it != own }
        if (variants.isEmpty()) return own
        val used = routineKeys()
        return if (own in used) own else variants.firstOrNull { it in used } ?: own
    }
}
