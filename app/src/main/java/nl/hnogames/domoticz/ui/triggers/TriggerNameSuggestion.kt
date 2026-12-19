package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind

/** Suggests a name for a new trigger. Pure; an empty result means "use the localized default of the kind". */
object TriggerNameSuggestion {
    const val MAX_PART = 24
    private const val SEPARATOR = " · "

    /**
     * [primary] and [secondary] are the captured source: Wi-Fi SSID; Bluetooth name then address; beacon name then
     * address; speech phrase; QR text; NFC tag id. The first non-blank one is used (Wi-Fi, speech and NFC use the primary only).
     * Joined with the device name when both exist.
     */
    fun suggest(kind: TriggerKind, primary: String?, secondary: String?, deviceName: String?): String {
        val source = when (kind) {
            TriggerKind.BLUETOOTH, TriggerKind.BEACON -> firstUsable(primary, secondary)
            else -> shorten(primary)
        }
        val device = shorten(deviceName)
        return when {
            source.isNotEmpty() && device.isNotEmpty() -> source + SEPARATOR + device
            source.isNotEmpty() -> source
            else -> device
        }
    }

    /** First line, whitespace collapsed, cut to [MAX_PART] characters with an ellipsis. */
    fun shorten(text: String?, max: Int = MAX_PART): String {
        val line = text.orEmpty().trim().lineSequence().firstOrNull().orEmpty().replace(Regex("\\s+"), " ").trim()
        return if (line.length <= max) line else line.substring(0, max - 1).trimEnd() + "…"
    }

    private fun firstUsable(vararg parts: String?): String = parts.map { shorten(it) }.firstOrNull { it.isNotEmpty() }.orEmpty()
}
