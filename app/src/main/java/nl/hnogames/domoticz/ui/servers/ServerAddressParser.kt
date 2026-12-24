package nl.hnogames.domoticz.ui.servers

/**
 * The parts of a typed or pasted address; null where the text does not name one. [host] has brackets when it is IPv6.
 * The login of a URL is here only, never in [host] or [directory]; the password does not show in [toString].
 */
data class ServerAddress(
    val host: String,
    val port: Int? = null,
    val secure: Boolean? = null,
    val directory: String? = null,
    val username: String? = null,
    val password: String? = null,
) {
    override fun toString() = "ServerAddress(host=$host, port=$port, secure=$secure, directory=$directory, " +
        "username=$username, password=${password?.let { "***" }})"
}

/** Pure: splits what is typed into the address field. An error never carries any of the text. */
object ServerAddressParser {
    enum class Error { EMPTY, SCHEME, HOST, PORT, USER_INFO }

    sealed class Result {
        data class Ok(val address: ServerAddress) : Result()
        data class Failed(val error: Error) : Result()
    }

    private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://")
    private val HOST = Regex("^[^\\s/\\\\?#@:\\[\\]]+$")
    private val IPV6 = Regex("^[0-9A-Fa-f:.]+(%[A-Za-z0-9_.~-]+)?$")

    fun parse(input: String): Result {
        var rest = input.trim()
        var secure: Boolean? = null
        SCHEME.find(rest)?.let {
            secure = when (it.groupValues[1].lowercase()) {
                "http" -> false
                "https" -> true
                else -> return Result.Failed(Error.SCHEME)
            }
            rest = rest.substring(it.value.length)
        }
        if (rest.isEmpty()) return Result.Failed(Error.EMPTY)

        val end = rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it }
        var authority = rest.substring(0, end)
        val tail = rest.substring(end)
        // an unencoded / ? or # in a password would put the rest of it into the folder
        if ('@' in tail) return Result.Failed(Error.USER_INFO)

        var username: String? = null
        var password: String? = null
        val at = authority.lastIndexOf('@')
        if (at >= 0) {
            val info = authority.substring(0, at)
            authority = authority.substring(at + 1)
            username = decode(info.substringBefore(':')).ifEmpty { null }
            if (':' in info) password = decode(info.substringAfter(':')).ifEmpty { null }
        }

        val host: String
        var portText: String? = null
        if (authority.startsWith("[")) {
            val close = authority.indexOf(']')
            if (close < 0) return Result.Failed(Error.HOST)
            val inner = authority.substring(1, close)
            val after = authority.substring(close + 1)
            if (':' !in inner || !IPV6.matches(inner)) return Result.Failed(Error.HOST)
            if (after.isNotEmpty()) {
                if (!after.startsWith(":")) return Result.Failed(Error.HOST)
                portText = after.substring(1)
            }
            host = "[$inner]"
        } else if (authority.count { it == ':' } > 1) {
            // IPv6 without brackets: it cannot name a port
            if (!IPV6.matches(authority)) return Result.Failed(Error.HOST)
            host = "[$authority]"
        } else {
            host = authority.substringBefore(':')
            if (':' in authority) portText = authority.substringAfter(':')
            if (!HOST.matches(host)) return Result.Failed(Error.HOST)
        }

        val port = if (portText.isNullOrEmpty()) null else port(portText) ?: return Result.Failed(Error.PORT)
        val path = tail.substringBefore('?').substringBefore('#')
        val directory = if (path.isEmpty() && secure == null) null else path.trim('/')
        return Result.Ok(ServerAddress(host, port, secure, directory, username, password))
    }

    /** The port [text] names, null outside 1-65535. */
    fun port(text: String): Int? =
        text.takeIf { t -> t.isNotEmpty() && t.all { it in '0'..'9' } }?.toIntOrNull()?.takeIf { it in 1..65535 }

    private fun decode(text: String): String =
        runCatching { java.net.URLDecoder.decode(text.replace("+", "%2B"), "UTF-8") }.getOrDefault(text)
}
