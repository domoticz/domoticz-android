package nl.hnogames.domoticz.ui

/** Pure validation for the add-beacon form. */
object BeaconInput {
    const val MAX_VALUE = 65535

    /** Major/minor: empty means 0, otherwise digits only within 0..65535; null when invalid. */
    fun parseNumber(text: CharSequence?): Int? {
        val t = text?.toString()?.trim().orEmpty()
        if (t.isEmpty()) return 0
        if (t.length > 5 || !t.all { it in '0'..'9' }) return null
        return t.toInt().takeIf { it <= MAX_VALUE }
    }

    /** The UUID is required (any non-blank text, as before). */
    fun isUuidValid(text: CharSequence?): Boolean = !text.isNullOrBlank()
}
