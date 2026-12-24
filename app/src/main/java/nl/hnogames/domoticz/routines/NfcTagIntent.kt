package nl.hnogames.domoticz.routines

/**
 * Pure rule for the tag id of an NFC intent. Only the system's tag dispatch intents count, and only with the tag
 * the system attaches ([tagPresent]); the id extra is never used, so an intent from any other app that carries one is ignored.
 */
object NfcTagIntent {
    private val SYSTEM_ACTIONS = setOf(
        "android.nfc.action.NDEF_DISCOVERED",
        "android.nfc.action.TECH_DISCOVERED",
        "android.nfc.action.TAG_DISCOVERED",
    )

    /** The tag id as upper case hex, from the system's tag only; null when the intent is not a tag dispatch or the tag has no id. */
    @JvmStatic
    fun tagId(action: String?, tagPresent: Boolean, tagId: ByteArray?): String? {
        if (action == null || action !in SYSTEM_ACTIONS || !tagPresent) return null
        return hex(tagId)
    }

    /**
     * The one id format of a tag: upper case hex of the tag's id bytes. The add flow (reader mode) and the runtime
     * dispatch both use it, so a stored entry matches the tag that was scanned to create it. Null for no or empty bytes.
     */
    @JvmStatic
    fun hex(bytes: ByteArray?): String? {
        val b = bytes?.takeIf { it.isNotEmpty() } ?: return null
        return b.joinToString("") { "%02X".format(it.toInt() and 0xff) }
    }
}
