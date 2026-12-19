package nl.hnogames.domoticz.triggers

/** What a stored wifi entry says about itself, for [WifiTransition]. */
data class WifiFacts(val ssid: String?, val enabled: Boolean)

/** Which entry carries the main (notified, remembered) action of a wifi change. */
enum class WifiPrimary {
    NONE,

    /** The entry of the network just joined: switch on. */
    CURRENT_ON,

    /** The previously remembered entry, the network was left: switch off. */
    PREVIOUS_OFF,
}

/**
 * [turnOffPrevious]: also switch the previous entry off (moved from one known network to another).
 * [forgetPrevious]: clear the remembered entry, it was switched off and no new entry takes its place.
 */
data class WifiPlan(val turnOffPrevious: Boolean, val primary: WifiPrimary, val forgetPrevious: Boolean = false)

/** Pure decisions of the wifi trigger worker. Keeps the order of rules the worker always had. */
object WifiTransition {
    /**
     * The SSID to act on, or null when nothing can be decided: no SSID, or a connected device whose SSID the system
     * hides (permission or location off: "<unknown ssid>"). A not connected device keeps its (placeholder) SSID so that
     * leaving a known network is still noticed. Quotes around the SSID are removed.
     */
    @JvmStatic
    fun currentSsid(raw: String?, connected: Boolean): String? {
        if (raw == null) return null
        if (connected && raw.contains("unknown")) return null
        return raw.replace("\"", "")
    }

    /**
     * The SSID to store, offer or compare for a chosen or typed [raw] name: the same quote removal and unknown check as
     * [currentSsid] applies for a connected device, so a stored entry matches what the worker sees. Null for nothing, a blank
     * name or the hidden placeholder ("<unknown ssid>").
     */
    @JvmStatic
    fun normalizeSsid(raw: String?): String? = currentSsid(raw, true)?.takeIf { it.isNotBlank() }

    /** The last entry whose SSID equals [current]; entries without an SSID never match. */
    @JvmStatic
    fun match(entries: List<WifiFacts>, current: String?): WifiFacts? {
        if (current == null) return null
        return entries.lastOrNull { it.ssid == current }
    }

    /**
     * @param current the entry of the network now connected, null for none of the known networks
     * @param previous the remembered entry of the last network that was switched on
     */
    @JvmStatic
    fun plan(current: WifiFacts?, previous: WifiFacts?): WifiPlan {
        if (current != null && previous != null) {
            if (previous.ssid == current.ssid) return WifiPlan(false, WifiPrimary.NONE) // already processed
            val primary = if (current.enabled) WifiPrimary.CURRENT_ON else WifiPrimary.NONE
            return WifiPlan(true, primary, forgetPrevious = primary == WifiPrimary.NONE)
        }
        if (current != null) return WifiPlan(false, if (current.enabled) WifiPrimary.CURRENT_ON else WifiPrimary.NONE)
        if (previous != null && previous.enabled) return WifiPlan(false, WifiPrimary.PREVIOUS_OFF)
        return WifiPlan(false, WifiPrimary.NONE)
    }
}
