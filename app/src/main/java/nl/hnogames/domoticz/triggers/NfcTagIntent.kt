package nl.hnogames.domoticz.triggers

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
        val bytes = tagId?.takeIf { it.isNotEmpty() } ?: return null
        return bytes.joinToString("") { "%02X".format(it.toInt() and 0xff) }
    }
}
