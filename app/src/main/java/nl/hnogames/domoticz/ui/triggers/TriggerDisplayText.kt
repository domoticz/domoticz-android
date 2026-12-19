package nl.hnogames.domoticz.ui.triggers

/**
 * Display only: shows a name that came from outside (a nearby Wi-Fi access point, a Bluetooth device) so that it cannot pose as another
 * name. The stored value and every comparison keep the raw text; only what is put on screen goes through [of].
 *
 * What is made visible, each as a marker like `⟨U+200E⟩` (one marker per character):
 * - direction marks, embeddings, overrides and isolates (see [TriggerQr.isBidiFormat]) and every other format character (zero width, tags, ...);
 * - control characters (tab, new line, NUL, ...), line and paragraph separators, lone surrogates and private use characters;
 * - spaces other than the plain one (no-break space, ideographic space, ...).
 * One exception: a zero width joiner between two symbols is part of an emoji sequence and is kept, so emoji show as they are.
 * Plain spaces inside the text are kept; plain spaces at the start or end are shown as `␣`, so "Home " differs from "Home".
 * A text of plain spaces only gives "". Text longer than [MAX] characters is cut at a character boundary and ends with "…".
 * Letters, digits, punctuation, accents, emoji and other multibyte text are kept as they are.
 */
object TriggerDisplayText {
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
                    isHidden(cp) -> marker(cp)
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

    private fun isHidden(cp: Int): Boolean {
        if (cp <= 0xFFFF && TriggerQr.isBidiFormat(cp.toChar())) return true
        return when (Character.getType(cp).toByte()) {
            Character.FORMAT, Character.CONTROL, Character.PRIVATE_USE, Character.SURROGATE,
            Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SPACE_SEPARATOR,
            -> true
            else -> false
        }
    }
}
