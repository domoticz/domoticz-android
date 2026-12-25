package nl.hnogames.domoticz.ui.servers

/** Pure: which names the form takes as a home Wi-Fi network. */
object SsidRules {
    enum class Refusal { EMPTY, UNKNOWN, DUPLICATE }

    /** What Android answers when it may not or can not name the network. */
    private const val UNKNOWN_SSID = "<unknown ssid>"

    /** Without the quotes Android puts around a name; case and spaces stay. */
    fun clean(raw: String?): String {
        val name = raw.orEmpty()
        val quoted = name.length > 1 && name.startsWith('"') && name.endsWith('"')
        return if (quoted) name.substring(1, name.length - 1) else name
    }

    /** Why [name], as [clean] gives it, is not added to [list]; null when it is. */
    fun refusal(name: String, list: List<String>): Refusal? = when {
        name.isBlank() -> Refusal.EMPTY
        name.equals(UNKNOWN_SSID, ignoreCase = true) -> Refusal.UNKNOWN
        list.any { clean(it).trim() == name.trim() } -> Refusal.DUPLICATE
        else -> null
    }
}
