package nl.hnogames.domoticz.speech

import java.util.Locale

/** What a spoken question is about. */
enum class VoiceSubject { TEMPERATURE, HUMIDITY, SETPOINT, POWER, ENERGY, STATE, LEVEL, VALUE }

/**
 * One reading of a question. [names] are the ways the thing asked about may be called, as words; one empty list when the
 * question names nothing ("how much power are we using").
 */
data class VoiceQuestion(val subject: VoiceSubject, val names: List<List<String>>)

/** What was heard is a question; [parses] is empty when no question pattern fits it. It is never a command. */
data class VoiceAsked(val heard: String, val parses: List<VoiceQuestion>)

/**
 * Pure: whether what was heard is a question. It is one when an alternative fits a question pattern or ends in "?", or when
 * the first one starts with a question word. There is nothing in the result that could be sent.
 */
class VoiceQuestions(
    patterns: Map<VoiceSubject, List<String>>,
    leads: Set<String>,
    fillers: Set<String>,
    onWord: String,
    offWord: String,
    private val locale: Locale,
) {
    private class Template(val subject: VoiceSubject, val prefix: List<String>, val suffix: List<String>, val named: Boolean)

    private val fillers = fillers.map { VoiceText.fold(it, locale) }.toSet()
    private val leads = leads.map { VoiceText.fold(it, locale) }.filter { it.isNotEmpty() }.toSet()
    private val switchWords = listOf(onWord, offWord).map { VoiceText.fold(it, locale) }.filter { it.isNotEmpty() }.toSet()

    // the pattern with the most words wins: "what is temperature {name}" before "what is {name}"
    private val templates: List<Template> = patterns.flatMap { (subject, list) ->
        list.map { pattern ->
            val at = pattern.indexOf(NAME)
            if (at < 0) Template(subject, words(pattern), emptyList(), false)
            else Template(subject, words(pattern.substring(0, at)), words(pattern.substring(at + NAME.length)), true)
        }
    }.filter { it.prefix.size + it.suffix.size > 0 }.sortedByDescending { it.prefix.size + it.suffix.size }

    private fun words(text: String): List<String> = VoiceText.tokens(VoiceText.fold(text, locale)).filter { it !in fillers }

    private fun parse(heard: List<String>): VoiceQuestion? {
        for (t in templates) {
            val fixed = t.prefix.size + t.suffix.size
            if (if (t.named) heard.size <= fixed else heard.size != fixed) continue
            if (heard.subList(0, t.prefix.size) != t.prefix) continue
            if (heard.subList(heard.size - t.suffix.size, heard.size) != t.suffix) continue
            if (!t.named) return VoiceQuestion(t.subject, listOf(emptyList()))
            val name = heard.subList(t.prefix.size, heard.size - t.suffix.size)
            // "living room temperature" may be the name of the sensor itself
            val whole = if (t.suffix.isEmpty() || t.subject == VoiceSubject.STATE) emptyList() else listOf(name + t.suffix)
            return VoiceQuestion(t.subject, listOf(name) + whole)
        }
        return null
    }

    /** Null when what was heard is not a question, so that it may be a command. */
    fun read(alternatives: List<String>): VoiceAsked? {
        var asked = false
        val parses = ArrayList<VoiceQuestion>()
        var first = true
        for (raw in alternatives.take(VoiceInterpreter.MAX_ALTERNATIVES)) {
            val text = raw.trim()
            if (text.isEmpty()) continue
            val heard = words(text.take(VoiceInterpreter.MAX_CHARS))
            val marked = text.endsWith("?")
            if (marked || (first && heard.firstOrNull() in leads)) asked = true
            first = false
            var parse = if (text.length > VoiceInterpreter.MAX_CHARS) null else parse(heard)
            if (parse != null) asked = true
            else if (marked && heard.isNotEmpty()) {
                parse = if (heard.size > 1 && heard.last() in switchWords) VoiceQuestion(VoiceSubject.STATE, listOf(heard.dropLast(1)))
                else VoiceQuestion(VoiceSubject.VALUE, listOf(heard))
            }
            if (parse != null && parse !in parses) parses.add(parse)
        }
        if (!asked) return null
        val heard = alternatives.firstOrNull { it.isNotBlank() }.orEmpty().take(VoiceInterpreter.MAX_CHARS).trim()
        return VoiceAsked(heard, parses)
    }

    /**
     * Whether a saved phrase that matched may still run although [asked] is set: only the very words the user saved, as the
     * first thing heard. A phrase taken from a question by cutting "on" or "off" from it never runs.
     */
    fun savedPhraseWins(match: SpeechMatch, alternatives: List<String>, normalize: (String?) -> String): Boolean =
        match is SpeechMatch.Matched && match.action == SpeechAction.TOGGLE &&
            match.heard == normalize(alternatives.firstOrNull { normalize(it).isNotEmpty() })

    companion object {
        private const val NAME = "{name}"

        /** [patterns] and [leads] as in the string resources: separated by `|`. */
        fun of(
            patterns: Map<VoiceSubject, String>, leads: String, fillers: String, onWord: String, offWord: String, locale: Locale,
        ): VoiceQuestions {
            fun split(s: String) = s.split('|').map { it.trim() }.filter { it.isNotEmpty() }
            return VoiceQuestions(
                patterns.mapValues { split(it.value) }, split(leads).toSet(), split(fillers).toSet(), onWord, offWord, locale,
            )
        }
    }
}
