package nl.hnogames.domoticz.speech

import java.util.Locale

/** A [catalog] with the folded, tokenized aliases of every candidate, built once so that ranking does not fold again. */
class VoiceIndex(val catalog: VoiceCatalog, val locale: Locale) {
    /** One candidate and the words of each of its aliases ([VoiceText.aliases]). */
    class Entry(val candidate: VoiceCandidate, val aliasTokens: List<List<String>>)

    val entries: List<Entry> = catalog.candidates.map { c ->
        Entry(c, VoiceText.aliases(c.name, locale).map { VoiceText.tokens(it) })
    }
}
