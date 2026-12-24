package nl.hnogames.domoticz.ui.routines

/** The id of a QR entry is the scanned text as hex (see QRCodeCaptureActivity); this reads it back for display (bidi format characters are dropped). */
object StarterQr {
    /** The text behind [id]; [id] itself when it is not valid hex of UTF-8 text. */
    fun text(id: String?): String {
        if (id == null) return ""
        if (id.isEmpty() || id.length % 2 != 0 || !id.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return id
        val bytes = ByteArray(id.length / 2) { id.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val text = String(bytes, Charsets.UTF_8)
        if (text.contains('\uFFFD') || text.any { it.isISOControl() && it != '\n' && it != '\t' }) return id
        return text.filterNot { isBidiFormat(it) }
    }

    /** The invisible direction marks (including the Arabic letter mark U+061C), embeddings, overrides and isolates: a code can use them to make its text read differently from what it is. */
    internal fun isBidiFormat(c: Char): Boolean =
        c == '\u061C' || c == '\u200E' || c == '\u200F' || c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069'

}
