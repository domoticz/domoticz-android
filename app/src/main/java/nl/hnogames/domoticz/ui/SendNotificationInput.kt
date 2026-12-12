package nl.hnogames.domoticz.ui

/** Pure helpers for the send-notification form. */
object SendNotificationInput {
    const val DEFAULT_SYSTEM = "fcm"

    /** The selectable systems: "fcm" (mobile) first, then the server's other types by name (null/blank names and a second "fcm" skipped). */
    fun systems(typeNames: List<String?>): List<String> {
        val result = mutableListOf(DEFAULT_SYSTEM)
        for (name in typeNames) {
            if (!name.isNullOrBlank() && name != DEFAULT_SYSTEM && name !in result) result.add(name)
        }
        return result
    }

    /** The systems joined the way the Domoticz call expects them: separated by ";". */
    fun join(selected: List<String>): String = selected.joinToString(";")
}
