package nl.hnogames.domoticz.speech

import java.util.Locale

/** Pure: the translatable pieces of the spoken templates (separated by `|`) to a [VoiceGrammar] and to examples for the help. */
object VoiceTemplates {
    private const val NAME = "{name}"
    private const val VALUE = "{value}"

    private fun split(text: String): List<String> = text.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    private fun patterns(text: String): List<String> = split(text).filter { it.contains(NAME) }

    private fun valuePatterns(text: String): List<String> = patterns(text).filter { it.contains(VALUE) }

    /** Patterns are trimmed; a blank one and one without `{name}` are dropped. */
    @JvmStatic
    fun grammar(onPatterns: String, offPatterns: String, fillers: String, onWord: String, offWord: String, locale: Locale): VoiceGrammar =
        grammar(onPatterns, offPatterns, "", "", fillers, onWord, offWord, locale, VoiceNumberWords.NONE, VoiceUnits.NONE)

    /** As above, with the level patterns and the set patterns (each needs `{name}` and `{value}`), and the number words and units they hear. */
    @JvmStatic
    fun grammar(
        onPatterns: String, offPatterns: String, levelPatterns: String, setPatterns: String, fillers: String,
        onWord: String, offWord: String, locale: Locale, words: VoiceNumberWords, units: VoiceUnits,
        roomLightPatterns: String = "", roomAllPatterns: String = "",
    ): VoiceGrammar =
        VoiceGrammar(
            mapOf(
                VoiceIntent.ON to patterns(onPatterns), VoiceIntent.OFF to patterns(offPatterns),
                VoiceIntent.LEVEL to valuePatterns(levelPatterns), VoiceIntent.SET to valuePatterns(setPatterns),
            ),
            split(fillers).toSet(), onWord, offWord, locale, words, units,
            mapOf(VoiceRoomScope.LIGHTS to patterns(roomLightPatterns), VoiceRoomScope.ALL to patterns(roomAllPatterns))
                .filterValues { it.isNotEmpty() },
        )

    /** The number words of a language from its strings ([ones] 20 words, [tens] 8 words, the rest alternatives), all separated by `|`. */
    @JvmStatic
    fun numberWords(ones: String, tens: String, hundred: String, point: String, half: String, and: String, minus: String): VoiceNumberWords =
        VoiceNumberWords(split(ones), split(tens), split(hundred).toSet(), split(point).toSet(), split(half).toSet(), split(and).toSet(), split(minus).toSet())

    @JvmStatic
    fun units(percent: String, degrees: String): VoiceUnits = VoiceUnits(split(percent).toSet(), split(degrees).toSet())

    /** The first set pattern with [placeholder] for the name and [value] for the number; null when there is none. */
    @JvmStatic
    fun valueExample(setPatterns: String, placeholder: String, value: String): String? =
        valuePatterns(setPatterns).firstOrNull()?.replace(NAME, placeholder)?.replace(VALUE, value)

    /** The first room pattern with [room] for the name; null when the language has none. */
    @JvmStatic
    fun roomPhrase(patterns: String, room: String): String? = patterns(patterns).firstOrNull()?.replace(NAME, room)

    /** The first ON and the first OFF pattern with [placeholder] in place of `{name}`; null when either has none. */
    @JvmStatic
    fun examples(onPatterns: String, offPatterns: String, placeholder: String): Pair<String, String>? {
        val on = patterns(onPatterns).firstOrNull() ?: return null
        val off = patterns(offPatterns).firstOrNull() ?: return null
        return on.replace(NAME, placeholder) to off.replace(NAME, placeholder)
    }
}
