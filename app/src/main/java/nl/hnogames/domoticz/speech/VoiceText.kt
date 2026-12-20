package nl.hnogames.domoticz.speech

import java.text.Normalizer
import java.util.Locale

/** Pure text folding for matching what was heard against names. Not used for stored ids (see SpeechMatcher.normalize). */
object VoiceText {
    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex(" +")
    private val BRACKETED = Regex("\\s*[(\\[][^)\\]]*[)\\]]")

    /**
     * Lowercase in [locale], without accents, punctuation as a space (but a decimal "." or "," between digits stays),
     * "50%" as "50 %", "21°" as "21 °", a minus sign right before a digit and not inside a word ("-18") stays, single spaces, trimmed.
     */
    @JvmStatic
    fun fold(text: String?, locale: Locale): String {
        if (text.isNullOrEmpty()) return ""
        val lower = text.lowercase(locale)
        val plain = MARKS.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
        val out = StringBuilder(plain.length + 4)
        for (i in plain.indices) {
            val c = plain[i]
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
