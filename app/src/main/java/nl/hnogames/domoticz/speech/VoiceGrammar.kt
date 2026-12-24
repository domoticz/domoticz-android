package nl.hnogames.domoticz.speech

import java.util.Locale

/**
 * What a spoken command asks for. [LEVEL] is a percentage of a dimmer, light or percent blind, [SETPOINT] a temperature of a
 * thermostat, [SET] a number without a unit that the family of the thing named turns into one of the two.
 */
enum class VoiceIntent { ON, OFF, LEVEL, SETPOINT, SET }

/** One reading of a heard phrase: the [intent] and the words left for the name, and the [value] of a value command. */
data class VoiceParse(val intent: VoiceIntent, val nameTokens: List<String>, val pattern: String, val value: VoiceValue? = null)

/**
 * Templates of spoken commands. A pattern has one `{name}` between literal words ("turn on {name}", "{name} off", "turn {name} on");
 * the name is whatever sits between the words around it, one word or more. A [VoiceIntent.LEVEL], [VoiceIntent.SETPOINT] or
 * [VoiceIntent.SET] pattern has one `{value}` too ("set {name} to {value}"), with a literal word between the two slots; the value
 * is the words that make a number (with a unit word last), and a literal that occurs more than once between the slots is tried at each
 * place. Fillers are dropped from the heard phrase and the patterns. The patterns `{name} <onWord>` and `{name} <offWord>` are
 * always there, so "keuken aan" works with on = "aan".
 *
 * [roomPatterns] say how a room is named within the words for the name ("{name} lights", "everything in {name}");
 * without them no room is ever heard.
 */
class VoiceGrammar(
    patterns: Map<VoiceIntent, List<String>>,
    fillers: Set<String>,
    onWord: String = "",
    offWord: String = "",
    private val locale: Locale = Locale.ROOT,
    words: VoiceNumberWords = VoiceNumberWords.NONE,
    units: VoiceUnits = VoiceUnits.NONE,
    roomPatterns: Map<VoiceRoomScope, List<String>> = emptyMap(),
) {
    private class Template(
        val intent: VoiceIntent,
        val pattern: String,
        val prefix: List<String>,
        val middle: List<String>,
        val suffix: List<String>,
        val hasValue: Boolean,
        val nameFirst: Boolean,
    )

    val fillers: Set<String> = fillers.map { VoiceText.fold(it, locale) }.filter { it.isNotEmpty() }.toSet()
    private val words = VoiceNumberWords(
        words.ones.map { VoiceText.fold(it, locale) }, words.tens.map { VoiceText.fold(it, locale) },
        fold(words.hundred), fold(words.point), fold(words.half), fold(words.and), fold(words.minus),
    )
    private val units = VoiceUnits(fold(units.percent), fold(units.degrees))
    private val templates: List<Template>

    /** Scope, the words before the room and the words after it. */
    private val roomTemplates: List<Triple<VoiceRoomScope, List<String>, List<String>>> = roomPatterns.flatMap { (scope, list) ->
        list.mapNotNull { p ->
            val at = p.indexOf(NAME)
            if (at < 0 || p.indexOf(NAME, at + NAME.length) >= 0) null
            else Triple(scope, literal(p.substring(0, at)), literal(p.substring(at + NAME.length)))
        }
    }

    init {
        val all = ArrayList<Template>()
        for ((intent, list) in patterns) for (p in list) template(intent, p)?.let { all.add(it) }
        for ((intent, word) in listOf(VoiceIntent.ON to onWord, VoiceIntent.OFF to offWord))
            if (word.isNotBlank()) template(intent, "{name} $word")?.let { all.add(it) }
        templates = all
    }

    private fun fold(set: Set<String>): Set<String> = set.map { VoiceText.fold(it, locale) }.filter { it.isNotEmpty() }.toSet()

    private fun template(intent: VoiceIntent, pattern: String): Template? {
        val at = pattern.indexOf(NAME)
        if (at < 0 || pattern.indexOf(NAME, at + NAME.length) >= 0) return null
        val vat = pattern.indexOf(VALUE)
        if (vat >= 0 && pattern.indexOf(VALUE, vat + VALUE.length) >= 0) return null
        val valueIntent = intent != VoiceIntent.ON && intent != VoiceIntent.OFF
        if ((vat >= 0) != valueIntent) return null
        if (vat < 0) {
            return Template(
                intent, pattern, literal(pattern.substring(0, at)), emptyList(), literal(pattern.substring(at + NAME.length)),
                hasValue = false, nameFirst = true,
            )
        }
        val nameFirst = at < vat
        val firstEnd = if (nameFirst) at + NAME.length else vat + VALUE.length
        val secondAt = if (nameFirst) vat else at
        val secondEnd = secondAt + (if (nameFirst) VALUE.length else NAME.length)
        val middle = literal(pattern.substring(firstEnd, secondAt))
        // two slots with no word between them cannot be told apart
        if (middle.isEmpty()) return null
        return Template(
            intent, pattern, literal(pattern.substring(0, minOf(at, vat))), middle, literal(pattern.substring(secondEnd)),
            hasValue = true, nameFirst = nameFirst,
        )
    }

    private fun literal(text: String): List<String> = VoiceText.tokens(VoiceText.fold(text, locale)).filter { it !in fillers }

    private val numberWords: Set<String> =
        (this.words.ones + this.words.tens).filter { it.isNotBlank() }.toSet() + this.words.hundred + this.words.half
    private val tensWords: Set<String> = this.words.tens.filter { it.isNotBlank() }.toSet() + this.words.hundred
    private val DASH_WORD = Regex("(\\p{L}*)(\\s*)-(\\s*)(\\p{L}+)")

    /** True for a folded word that is, or holds, a number. */
    fun isNumber(token: String): Boolean = token.any { it.isDigit() } || token in numberWords

    /**
     * True when the sign of a number in the raw [text] may have been lost: a dash before a digit that folding drops
     * (see [VoiceText.signLost]), or a dash before a spelled number word ("to -eighteen"). A compound such as
     * "twenty-one" is not a lost sign. A value parse must then fail closed.
     */
    fun signLost(text: String): Boolean {
        if (VoiceText.signLost(text, locale)) return true
        val plain = text.map { if (VoiceText.isDash(it)) '-' else it }.joinToString("")
        return DASH_WORD.findAll(plain).any { m ->
            val next = VoiceText.fold(m.groupValues[4], locale)
            if (next !in numberWords) return@any false
            val glued = m.groupValues[2].isEmpty() && m.groupValues[3].isEmpty()
            val before = VoiceText.fold(m.groupValues[1], locale)
            !(glued && before in tensWords)
        }
    }

    /**
     * The readings of the name words as a room: what each room pattern leaves for the room's name, and then the words as
     * they are, which mean its lights. Empty without room patterns.
     */
    fun rooms(nameTokens: List<String>): List<Pair<VoiceRoomScope, List<String>>> {
        if (roomTemplates.isEmpty() || nameTokens.isEmpty()) return emptyList()
        val out = ArrayList<Pair<VoiceRoomScope, List<String>>>()
        for ((scope, prefix, suffix) in roomTemplates) {
            if (nameTokens.size <= prefix.size + suffix.size) continue
            if (nameTokens.subList(0, prefix.size) != prefix) continue
            if (nameTokens.subList(nameTokens.size - suffix.size, nameTokens.size) != suffix) continue
            out.add(scope to nameTokens.subList(prefix.size, nameTokens.size - suffix.size))
        }
        out.add(VoiceRoomScope.LIGHTS to nameTokens)
        return out
    }

    /** True when the folded phrase holds a spoken minus word ([VoiceNumberWords.minus]), whether or not a number follows it that parses. */
    fun hasMinusWord(folded: String): Boolean = VoiceText.tokens(folded).any { it in words.minus }

    /**
     * Every reading of the folded phrase (see [VoiceText.fold]), in pattern order; empty when no pattern fits. A reading of a
     * value pattern needs value words that make a number; its intent follows the unit (see [resolve]).
     */
    fun parse(folded: String, signLost: Boolean = false): List<VoiceParse> {
        val heard = VoiceText.tokens(folded).filter { it !in fillers }
        val out = ArrayList<VoiceParse>()
        fun add(p: VoiceParse) {
            if (out.none { it.intent == p.intent && it.nameTokens == p.nameTokens && it.value == p.value }) out.add(p)
        }
        for (t in templates) {
            val slots = if (t.hasValue) t.middle.size + 2 else 1
            if (heard.size < t.prefix.size + t.suffix.size + slots) continue
            if (heard.subList(0, t.prefix.size) != t.prefix) continue
            if (heard.subList(heard.size - t.suffix.size, heard.size) != t.suffix) continue
            val rest = heard.subList(t.prefix.size, heard.size - t.suffix.size)
            if (t.hasValue && signLost) continue
            if (!t.hasValue) {
                add(VoiceParse(t.intent, rest, t.pattern))
                continue
            }
            val m = t.middle.size
            for (i in 1..(rest.size - m - 1)) {
                if (rest.subList(i, i + m) != t.middle) continue
                val first = rest.subList(0, i)
                val second = rest.subList(i + m, rest.size)
                val name = if (t.nameFirst) first else second
                val value = VoiceValues.value(if (t.nameFirst) second else first, words, units) ?: continue
                val intent = resolve(t.intent, value.unit) ?: continue
                add(VoiceParse(intent, name, t.pattern, value))
            }
        }
        return out
    }

    companion object {
        private const val NAME = "{name}"
        private const val VALUE = "{value}"

        /**
         * The intent a pattern of [intent] gives for a value said with [unit], null when they do not go together (a level in
         * degrees, a setpoint in percent). A [VoiceIntent.SET] with a % is a level, with a degree a setpoint, and stays a
         * [VoiceIntent.SET] without a unit, to be settled by the family of the thing named.
         */
        @JvmStatic
        fun resolve(intent: VoiceIntent, unit: VoiceUnit): VoiceIntent? = when (intent) {
            VoiceIntent.LEVEL -> if (unit == VoiceUnit.DEGREES) null else VoiceIntent.LEVEL
            VoiceIntent.SETPOINT -> if (unit == VoiceUnit.PERCENT) null else VoiceIntent.SETPOINT
            VoiceIntent.SET -> when (unit) {
                VoiceUnit.PERCENT -> VoiceIntent.LEVEL
                VoiceUnit.DEGREES -> VoiceIntent.SETPOINT
                VoiceUnit.NONE -> VoiceIntent.SET
            }
            else -> null
        }
    }
}
