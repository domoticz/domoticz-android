package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.UsefulBits

/**
 * [server] is where the widget fetches from, null when it cannot be resolved. [legacy] marks a widget that was
 * saved before widgets were pinned to a server: it follows the app's active server until its first successful
 * refresh, which then stores the pin ([pinId] and [pinName]).
 */
data class ServerResolution(val server: ServerInfo?, val legacy: Boolean) {
    val pinId: String? get() = server?.serverUniqueId
    val pinName: String? get() = server?.serverName
}

/** Pure server decisions for widgets. */
object WidgetServers {
    /**
     * Pinned rows match by unique id, then name ([ServerMatch]). A row with neither (saved before pinning) uses
     * [active], as found in [servers]; it is [ServerResolution.legacy]. A pinned row whose server is gone, and a
     * legacy row without any usable active server, resolve to null: the widget shows "server not found".
     */
    @JvmStatic
    fun resolve(servers: List<ServerInfo>?, serverId: String?, serverName: String?, active: ServerInfo?): ServerResolution {
        val list = servers ?: emptyList()
        if (serverId.isNullOrEmpty() && serverName.isNullOrEmpty()) {
            val match = active?.let { ServerMatch.find(list, it.serverUniqueId, it.serverName) }
            return ServerResolution(match, legacy = true)
        }
        return ServerResolution(ServerMatch.find(list, serverId, serverName), legacy = false)
    }

    /**
     * The scope of a widget server's session cookie (the "SID_<scope>" and "CookieExpire_<scope>" keys).
     *
     * ServerInfo.getServerUniqueId() is not a stable key: a server saved without an id gets one generated in
     * memory (an MD5 of its URLs), so it changes when the URLs are edited and is not in the persisted list.
     * The server name is the one thing the persisted list always has and keeps unique, so the scope is a hash
     * of it. Nothing is written to the server list for this, and the scope is the same on every refresh and
     * in every process. Renaming a server starts a new session (one more key, one new login).
     */
    @JvmStatic
    fun sessionScope(serverName: String?): String =
        if (serverName.isNullOrEmpty()) "default" else "n" + UsefulBits.getMd5String(serverName)
}
