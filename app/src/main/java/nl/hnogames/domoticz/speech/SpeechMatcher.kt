package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import java.util.Locale

/** Action sent to handleSwitch: -1 toggles, 1 switches on, 0 switches off. */
enum class SpeechAction(val jsonAction: Int) {
    TOGGLE(-1),
    ON(1),
    OFF(0)
}

sealed class SpeechMatch {
    data class Matched(val info: SpeechInfo, val action: SpeechAction, val heard: String) : SpeechMatch()
    data class Disabled(val info: SpeechInfo, val heard: String) : SpeechMatch()
    data class NotFound(val heard: String, val suggestions: List<SpeechInfo>) : SpeechMatch()
}

class SpeechMatcher(onWord: String, offWord: String, private val locale: Locale) {
    /** The on and off words as a phrase holds them. */
    val on = normalize(onWord)
    val off = normalize(offWord)

    fun normalize(text: String?): String =
        (text ?: "").lowercase(locale).trim()
            .replace(Regex("\\s+"), " ")
            .trimEnd('.', ',', '!', '?')
            .trim()

    /** Splits a trailing on/off word off the phrase; null when there is none. */
    private fun splitAction(phrase: String): Pair<String, SpeechAction>? {
        // On/off words are assumed to be single tokens (true for all current translations).
        val idx = phrase.lastIndexOf(' ')
        if (idx < 0) return null
        val word = phrase.substring(idx + 1)
        val action = when {
            word.isNotEmpty() && word == on -> SpeechAction.ON
            word.isNotEmpty() && word == off -> SpeechAction.OFF
            else -> return null
        }
        return phrase.substring(0, idx).trim() to action
    }

    fun match(alternatives: List<String>?, commands: List<SpeechInfo>?): SpeechMatch {
        val phrases = alternatives?.map { normalize(it) }?.filter { it.isNotEmpty() }.orEmpty()
        if (phrases.isEmpty()) return SpeechMatch.NotFound("", emptyList())
        val list = commands.orEmpty()
        val keys = list.map { it to setOf(normalize(it.id), normalize(it.name)).filter { k -> k.isNotEmpty() } }

        var disabled: SpeechMatch.Disabled? = null
        for (phrase in phrases) {
            val candidates = ArrayList<Pair<String, SpeechAction>>()
            candidates.add(phrase to SpeechAction.TOGGLE)
            splitAction(phrase)?.let { if (it.first.isNotEmpty()) candidates.add(it) }
            for ((text, action) in candidates) {
                val hits = keys.filter { text in it.second }.map { it.first }
                hits.firstOrNull { it.isEnabled }?.let { return SpeechMatch.Matched(it, action, phrase) }
                if (disabled == null && hits.isNotEmpty()) disabled = SpeechMatch.Disabled(hits[0], phrase)
            }
        }
        disabled?.let { return it }

        val heard = phrases[0]
        return SpeechMatch.NotFound(heard, suggest(heard, list))
    }

    private fun suggest(heard: String, commands: List<SpeechInfo>): List<SpeechInfo> {
        val target = splitAction(heard)?.first?.takeIf { it.isNotEmpty() } ?: heard
        return commands.filter { it.isEnabled }
            .map { cmd ->
                cmd to listOf(normalize(cmd.id), normalize(cmd.name))
                    .filter { it.isNotEmpty() }
                    .maxOfOrNull { similarity(target, it) }.let { it ?: 0.0 }
            }
            .filter { it.second >= THRESHOLD }
            .sortedByDescending { it.second }
            .take(MAX_SUGGESTIONS)
            .map { it.first }
    }

    private fun similarity(a: String, b: String): Double {
        val max = maxOf(a.length, b.length)
        if (max == 0) return 1.0
        return 1.0 - levenshtein(a, b).toDouble() / max
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }

    companion object {
        private const val THRESHOLD = 0.5
        private const val MAX_SUGGESTIONS = 3
    }
}
