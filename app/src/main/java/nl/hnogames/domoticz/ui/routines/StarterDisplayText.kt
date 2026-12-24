package nl.hnogames.domoticz.ui.routines

/**
 * Display only: shows a name that came from outside (a nearby Wi-Fi access point, a Bluetooth device) so that it cannot pose as another
 * name. The stored value and every comparison keep the raw text; only what is put on screen goes through [of].
 *
 * What is made visible, each as a marker like `⟨U+200E⟩` (one marker per character):
 * - direction marks, embeddings, overrides and isolates (see [StarterQr.isBidiFormat]) and every other format character (zero width, tags, ...);
 * - control characters (tab, new line, NUL, ...), line and paragraph separators, lone surrogates and private use characters;
 * - spaces other than the plain one (no-break space, ideographic space, ...).
 * - variation selectors (U+FE00-FE0F, U+E0100-E01EF), except U+FE0F right after a symbol or in a keycap; the invisible fillers and marks
 *   U+034F, U+115F, U+1160, U+17B4, U+17B5, U+180B-180F, U+2800, U+3164, U+FFA0; and unassigned code points.
 * One exception: a zero width joiner between two symbols is part of an emoji sequence and is kept, so emoji show as they are.
 * Plain spaces inside the text are kept; plain spaces at the start or end are shown as `␣`, so "Home " differs from "Home".
 * A text of plain spaces only gives "". Text longer than [MAX] characters is cut at a character boundary and ends with "…".
 * Letters, digits, punctuation, accents, emoji and other multibyte text are kept as they are.
 */
object StarterDisplayText {
    /** The longest text shown, the cut marker included. */
    const val MAX = 64

    private const val SPACE_MARK = "␣"
    private const val ELLIPSIS = "…"
    private const val ZWJ = 0x200D

    fun of(raw: String?, max: Int = MAX): String {
        if (raw.isNullOrEmpty()) return ""
        val cps = raw.codePoints().toArray()
        val first = cps.indexOfFirst { it != ' '.code }
        if (first < 0) return ""
        val last = cps.indexOfLast { it != ' '.code }
        val pieces = ArrayList<String>(cps.size)
        for (i in cps.indices) {
            val cp = cps[i]
            pieces.add(
                when {
                    cp == ' '.code -> if (i < first || i > last) SPACE_MARK else " "
                    cp == ZWJ && i > 0 && i < cps.size - 1 && isSymbol(cps[i - 1]) && isSymbol(cps[i + 1]) -> "\u200D"
                    isHidden(cp, if (i > 0) cps[i - 1] else -1, if (i + 1 < cps.size) cps[i + 1] else -1) -> marker(cp)
                    else -> String(Character.toChars(cp))
                },
            )
        }
        if (pieces.sumOf { it.length } <= max) return pieces.joinToString("")
        val out = StringBuilder()
        for (p in pieces) {
            if (out.length + p.length > max - ELLIPSIS.length) break
            out.append(p)
        }
        return out.toString() + ELLIPSIS
    }

    /** The marker of [cp]: its code point in hex, at least four digits. */
    fun marker(cp: Int): String = "⟨U+" + Integer.toHexString(cp).uppercase().padStart(4, '0') + "⟩"

    private fun isSymbol(cp: Int): Boolean =
        cp >= 0x1F000 || Character.getType(cp) == Character.OTHER_SYMBOL.toInt() || cp == 0xFE0F || cp == 0x20E3

    /** Invisible characters that are not format characters: fillers, Mongolian and Khmer vowel marks, combining grapheme joiner, braille blank. */
    private val INVISIBLE = intArrayOf(0x034F, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x180B, 0x180C, 0x180D, 0x180E, 0x180F, 0x2800, 0x3164, 0xFFA0)

    private fun isVariationSelector(cp: Int): Boolean = cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF

    /** U+FE0F selects emoji presentation: harmless right after a symbol, or inside a keycap (digit, FE0F, U+20E3). */
    private fun isEmojiSelector(cp: Int, prev: Int, next: Int): Boolean =
        cp == 0xFE0F && prev >= 0 && ((prev != 0xFE0F && isSymbol(prev)) || next == 0x20E3)

    private fun isHidden(cp: Int, prev: Int, next: Int): Boolean {
        if (cp <= 0xFFFF && StarterQr.isBidiFormat(cp.toChar())) return true
        if (isVariationSelector(cp)) return !isEmojiSelector(cp, prev, next)
        if (cp in INVISIBLE) return true
        return when (Character.getType(cp).toByte()) {
            Character.FORMAT, Character.CONTROL, Character.PRIVATE_USE, Character.SURROGATE,
            Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SPACE_SEPARATOR,
            Character.UNASSIGNED,
            -> true
            else -> false
        }
    }
}
