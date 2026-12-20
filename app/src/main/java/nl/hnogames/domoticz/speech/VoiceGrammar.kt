package nl.hnogames.domoticz.speech

import java.util.Locale

/** What a spoken command asks for. Later steps add SET and ASK. */
enum class VoiceIntent { ON, OFF }

/** One reading of a heard phrase: the [intent] and the words left for the name. */
data class VoiceParse(val intent: VoiceIntent, val nameTokens: List<String>, val pattern: String)

/**
 * Templates of spoken commands. A pattern has one `{name}` between literal words ("turn on {name}", "{name} off", "turn {name} on");
 * the name is whatever sits between the words around it, one word or more. Fillers are dropped from the heard phrase and the
 * patterns. The patterns `{name} <onWord>` and `{name} <offWord>` are always there, so "keuken aan" works with on = "aan".
 */
class VoiceGrammar(
    patterns: Map<VoiceIntent, List<String>>,
    fillers: Set<String>,
    onWord: String = "",
    offWord: String = "",
    private val locale: Locale = Locale.ROOT,
) {
    private class Template(val intent: VoiceIntent, val pattern: String, val prefix: List<String>, val suffix: List<String>)

    val fillers: Set<String> = fillers.map { VoiceText.fold(it, locale) }.filter { it.isNotEmpty() }.toSet()
    private val templates: List<Template>

    init {
        val all = ArrayList<Template>()
        for ((intent, list) in patterns) for (p in list) template(intent, p)?.let { all.add(it) }
        for ((intent, word) in listOf(VoiceIntent.ON to onWord, VoiceIntent.OFF to offWord))
            if (word.isNotBlank()) template(intent, "{name} $word")?.let { all.add(it) }
        templates = all
    }

    private fun template(intent: VoiceIntent, pattern: String): Template? {
        val at = pattern.indexOf(NAME)
        if (at < 0 || pattern.indexOf(NAME, at + NAME.length) >= 0) return null
        val prefix = literal(pattern.substring(0, at))
        val suffix = literal(pattern.substring(at + NAME.length))
        return Template(intent, pattern, prefix, suffix)
    }

    private fun literal(text: String): List<String> = VoiceText.tokens(VoiceText.fold(text, locale)).filter { it !in fillers }

    /** Every reading of the folded phrase (see [VoiceText.fold]), in pattern order; empty when no pattern fits. */
    fun parse(folded: String): List<VoiceParse> {
        val heard = VoiceText.tokens(folded).filter { it !in fillers }
        val out = ArrayList<VoiceParse>()
        for (t in templates) {
            if (heard.size < t.prefix.size + t.suffix.size + 1) continue
            if (heard.subList(0, t.prefix.size) != t.prefix) continue
            if (heard.subList(heard.size - t.suffix.size, heard.size) != t.suffix) continue
            val name = heard.subList(t.prefix.size, heard.size - t.suffix.size)
            val parse = VoiceParse(t.intent, name, t.pattern)
            if (out.none { it.intent == parse.intent && it.nameTokens == parse.nameTokens }) out.add(parse)
        }
        return out
    }

    private companion object {
        const val NAME = "{name}"
    }
}
