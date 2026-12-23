package nl.hnogames.domoticz.speech

import java.math.BigDecimal

/**
 * The spoken number words of one language, already folded ([VoiceText.fold]). [ones] holds 0..19 by index, [tens] holds
 * 20, 30 .. 90 by index (index 0 is twenty). An empty or blank entry is never matched.
 */
data class VoiceNumberWords(
    val ones: List<String>,
    val tens: List<String>,
    val hundred: Set<String>,
    val point: Set<String>,
    val half: Set<String>,
    val and: Set<String>,
    val minus: Set<String>,
) {
    companion object {
        @JvmField
        val NONE = VoiceNumberWords(emptyList(), emptyList(), emptySet(), emptySet(), emptySet(), emptySet(), emptySet())
    }
}

/** Pure: a number from the words heard. Never clamps and never rounds: what does not fit is null. */
object VoiceNumbers {
    const val MAX_TOKENS = 6
    const val MAX_DECIMALS = 2
    private val MAX = BigDecimal(1000)
    private val DIGITS = Regex("-?\\d{1,4}([.,]\\d{1,2})?")

    /**
     * The number of [tokens] (one digit token, a minus word and one unsigned digit token, or words), at most 1000 in size and
     * 2 decimals; null when it is not exactly one number.
     */
    @JvmStatic
    fun parse(tokens: List<String>, words: VoiceNumberWords): BigDecimal? {
        if (tokens.isEmpty() || tokens.size > MAX_TOKENS) return null
        val v = when {
            tokens.size == 1 && DIGITS.matches(tokens[0]) -> digits(tokens[0])
            tokens.size == 2 && tokens[0] in words.minus && DIGITS.matches(tokens[1]) && !tokens[1].startsWith("-") ->
                digits(tokens[1]).negate()
            else -> spoken(tokens, words)
        }
        if (v == null || v.abs() > MAX) return null
        val n = v.stripTrailingZeros()
        return if (n.scale() < 0) n.setScale(0) else n
    }

    private fun digits(token: String) = BigDecimal(token.replace(',', '.'))

    private fun lookup(list: List<String>): Map<String, Int> {
        val m = HashMap<String, Int>()
        list.forEachIndexed { i, w -> if (w.isNotBlank()) m.putIfAbsent(w, i) }
        return m
    }

    private fun spoken(all: List<String>, w: VoiceNumberWords): BigDecimal? {
        val ones = lookup(w.ones)
        val tens = lookup(w.tens)
        var i = 0
        val negative = all[0] in w.minus
        if (negative) i++
        if (i >= all.size) return null
        val t = all[i]
        var whole: Int
        if (t in w.hundred) {
            whole = 100
            i++
        } else if (ones[t] == 1 && i + 1 < all.size && all[i + 1] in w.hundred) {
            whole = 100
            i += 2
        } else if (tens.containsKey(t)) {
            whole = (tens.getValue(t) + 2) * 10
            i++
            val o = all.getOrNull(i)?.let { ones[it] }
            if (o != null && o in 1..9) {
                whole += o
                i++
            }
        } else {
            whole = ones[t] ?: return null
            i++
        }
        var result = BigDecimal(whole)
        if (i < all.size) {
            if (all[i] in w.point) {
                i++
                val digits = all.subList(i, all.size).map { ones[it]?.takeIf { d -> d in 0..9 } ?: return null }
                if (digits.isEmpty() || digits.size > MAX_DECIMALS) return null
                result = result.add(BigDecimal(digits.joinToString("")).movePointLeft(digits.size))
                i = all.size
            } else {
                val and = all[i] in w.and
                if (and) i++
                if (and && i >= all.size) return null
                if (i == all.size - 1 && all[i] in w.half) {
                    result = result.add(BigDecimal("0.5"))
                    i++
                }
            }
        }
        if (i != all.size) return null
        return if (negative) result.negate() else result
    }
}
