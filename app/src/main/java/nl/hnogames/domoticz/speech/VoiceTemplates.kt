package nl.hnogames.domoticz.speech

import java.util.Locale

/** Pure: the translatable pieces of the spoken templates (separated by `|`) to a [VoiceGrammar] and to examples for the help. */
object VoiceTemplates {
    private const val NAME = "{name}"

    private fun split(text: String): List<String> = text.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    private fun patterns(text: String): List<String> = split(text).filter { it.contains(NAME) }

    /** Patterns are trimmed; a blank one and one without `{name}` are dropped. */
    @JvmStatic
    fun grammar(onPatterns: String, offPatterns: String, fillers: String, onWord: String, offWord: String, locale: Locale): VoiceGrammar =
        VoiceGrammar(
            mapOf(VoiceIntent.ON to patterns(onPatterns), VoiceIntent.OFF to patterns(offPatterns)),
            split(fillers).toSet(), onWord, offWord, locale,
        )

    /** The first ON and the first OFF pattern with [placeholder] in place of `{name}`; null when either has none. */
    @JvmStatic
    fun examples(onPatterns: String, offPatterns: String, placeholder: String): Pair<String, String>? {
        val on = patterns(onPatterns).firstOrNull() ?: return null
        val off = patterns(offPatterns).firstOrNull() ?: return null
        return on.replace(NAME, placeholder) to off.replace(NAME, placeholder)
    }
}
