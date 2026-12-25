package nl.hnogames.domoticz.utils

/** Pure: the names in what Android last saw of the Wi-Fi around. */
object WifiNetworks {
    /** [connected] is the network the phone is on; [nearby] are the other ones. */
    class Visible(val connected: String?, val nearby: List<String>)

    /**
     * [connectedRaw] and [scanRaw] are what the system gave (quoted, placeholder or null entries included). [normalize]
     * gives the name to use, or null for an unusable one. Each name once, the connected one not among the nearby ones,
     * which are sorted ignoring case.
     */
    fun visible(connectedRaw: String?, scanRaw: List<String?>, normalize: (String?) -> String?): Visible {
        val connected = normalize(connectedRaw)
        val nearby = scanRaw.mapNotNull(normalize).distinct().filter { it != connected }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
        return Visible(connected, nearby)
    }
}
