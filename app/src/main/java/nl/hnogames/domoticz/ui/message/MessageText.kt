package nl.hnogames.domoticz.ui.message

/** Keeps addresses out of messages: they end up on screenshots and in the hands of others. */
object MessageText {
    private val URL = Regex("""[a-z][a-z0-9+.\-]*://\S""", RegexOption.IGNORE_CASE)
    private val IPV4 = Regex("""(?<![\d.])(\d{1,3}\.){3}\d{1,3}(?!\.?\d)""")

    // at least five groups, or a "::": a time of day has neither
    private val IPV6 = Regex(
        """(?<![\w:])(([0-9a-f]{1,4}:){4,7}[0-9a-f]{1,4}|([0-9a-f]{1,4}:)+:([0-9a-f]{1,4}(:[0-9a-f]{1,4})*)?""" +
            """|::[0-9a-f]{1,4}(:[0-9a-f]{1,4})*)(?![\w:])""",
        RegexOption.IGNORE_CASE,
    )

    /** A host of this name is also the name of the product, so it only counts where it is used as an address. */
    private const val PRODUCT = "domoticz"

    /** [text], or [generic] when it holds a URL, an IP address or one of [hosts]. */
    fun safe(text: String?, hosts: Collection<String>, generic: String): String {
        val told = text.orEmpty()
        val address = URL.containsMatchIn(told) || IPV4.containsMatchIn(told) || IPV6.containsMatchIn(told) ||
            hosts.any { names(told, it) }
        return if (address) generic else told
    }

    /** The host of a server address as the user stored it: with or without scheme, port and path. */
    fun hostOf(address: String?): String? {
        val authority = address?.trim().orEmpty().substringAfter("://").substringBefore('/').substringAfterLast('@')
        val host = when {
            authority.startsWith("[") -> authority.substring(1).substringBefore(']')
            // more than one colon without brackets is an address of its own
            authority.count { it == ':' } == 1 -> authority.substringBefore(':')
            else -> authority
        }
        return host.ifEmpty { null }
    }

    private fun names(text: String, host: String): Boolean {
        if (host.isEmpty()) return false
        val name = Regex.escape(host)
        val pattern = if (host.equals(PRODUCT, ignoreCase = true)) {
            """["'/]$name(?![\w\-])|(?<![\w.\-])$name:\d"""
        } else {
            """(?<![\w\-])$name(?![\w\-]|\.\w)"""
        }
        return Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(text)
    }
}
