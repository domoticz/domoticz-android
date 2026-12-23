package nl.hnogames.domoticz.speech

import java.text.Normalizer
import java.util.Locale

/** Pure text folding for matching what was heard against names. Not used for stored ids (see SpeechMatcher.normalize). */
object VoiceText {
    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex(" +")
    private val BRACKETED = Regex("\\s*[(\\[][^)\\]]*[)\\]]")

    /** Minus glyphs that are not in the Unicode dash punctuation class. */
    private val MINUS_SIGNS = "\u207B\u208B\u2043\u2212\u2796\u02D7"
    private val DASH_DIGIT = Regex("-\\s*[.,]?\\s*\\d")
    private val KEPT_SIGN = Regex("(^| )-\\d")

    /** A hyphen, any Unicode dash punctuation (U+2010..2015, U+FE58, U+FE63, U+FF0D, U+2043 ...) or a minus glyph. */
    @JvmStatic
    fun isDash(c: Char) = c == '-' || Character.getType(c) == Character.DASH_PUNCTUATION.toInt() || MINUS_SIGNS.indexOf(c) >= 0

    /**
     * True when a dash or minus glyph stands before a digit in [text] ("- 18", "to-18", "-.5") and [fold] does not keep it as a sign,
     * so a number after it would lose its sign. A value parse must then fail closed.
     */
    @JvmStatic
    fun signLost(text: String?, locale: Locale): Boolean {
        if (text.isNullOrEmpty()) return false
        val raw = DASH_DIGIT.findAll(text.map { if (isDash(it)) '-' else it }.joinToString("")).count()
        return raw > KEPT_SIGN.findAll(fold(text, locale)).count()
    }

    /**
     * True when a "." or "," in [text] stands right before a digit with no digit before it (".5", "minus ,5", "to.5"):
     * [fold] drops the mark, so the number would read ten times too large or more. A value parse must then fail closed.
     */
    @JvmStatic
    fun leadingMark(text: String): Boolean = text.indices.any { i ->
        (text[i] == '.' || text[i] == ',') && text.getOrNull(i + 1)?.isDigit() == true && text.getOrNull(i - 1)?.isDigit() != true
    }

    /**
     * Lowercase in [locale], without accents, punctuation as a space (but a decimal "." or "," between digits stays),
     * "50%" as "50 %", "21°" as "21 °", a minus sign (also U+2212 and the Unicode dashes) right before a digit and not inside a word ("-18") stays, single spaces, trimmed.
     */
    @JvmStatic
    fun fold(text: String?, locale: Locale): String {
        if (text.isNullOrEmpty()) return ""
        val lower = text.lowercase(locale)
        val plain = MARKS.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
        val out = StringBuilder(plain.length + 4)
        for (i in plain.indices) {
            val c = plain[i].let { if (isDash(it) && i < plain.length - 1 && plain[i + 1].isDigit()) '-' else it }
            when {
                c == '%' || c == '°' -> out.append(' ').append(c).append(' ')
                c == '-' && i < plain.length - 1 && plain[i + 1].isDigit() && (i == 0 || !plain[i - 1].isLetterOrDigit()) -> out.append(c)
                (c == '.' || c == ',') && i > 0 && i < plain.length - 1 &&
                    plain[i - 1].isDigit() && plain[i + 1].isDigit() -> out.append(c)
                c.isLetterOrDigit() -> out.append(c)
                else -> out.append(' ')
            }
        }
        return out.toString().trim().replace(SPACES, " ")
    }

    /** The words of a folded text. */
    @JvmStatic
    fun tokens(folded: String): List<String> = folded.split(' ').filter { it.isNotEmpty() }

    /** The folded full name, plus the folded name without its bracketed part ("Lamp (Hue)" gives "lamp hue" and "lamp"). */
    @JvmStatic
    fun aliases(name: String?, locale: Locale): List<String> {
        val full = fold(name, locale)
        if (full.isEmpty()) return emptyList()
        val bare = fold(BRACKETED.replace(name.orEmpty(), ""), locale)
        return if (bare.isEmpty() || bare == full) listOf(full) else listOf(full, bare)
    }
}
