package nl.hnogames.domoticz.permissions

import android.content.Context
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.ServerInfo

/** Decides whether a configured server is a LAN server, which needs the local network permission on Android 17+. */
object LocalNetwork {
    /** The start-up check asks at most once per app process, the Permissions overview is there for the rest. */
    @JvmField
    @Volatile
    var askedThisSession = false

    /** True when [server] has a local address or an address that is on the local network. */
    @JvmStatic
    fun usesLocalNetwork(server: ServerInfo?): Boolean {
        if (server == null) return false
        if (server.getIsLocalServerAddressDifferent() && !server.getLocalServerUrl().isNullOrBlank()) return true
        return isLocalHost(server.getLocalServerUrl()) || isLocalHost(server.getRemoteServerUrl())
    }

    /** True when any enabled server needs the local network. */
    @JvmStatic
    fun isNeeded(context: Context): Boolean = runCatching {
        StaticHelper.getServerUtil(context).getEnabledServerList().any { usesLocalNetwork(it) }
    }.getOrDefault(false)

    /** True when the permission applies on this Android version, is not granted and a server needs it. */
    @JvmStatic
    fun isMissing(context: Context): Boolean =
        !PermissionGate.isUsable(context, Feature.LOCAL_NETWORK) && isNeeded(context)

    /** Private IPv4 ranges, link-local, loopback, `.local`/`.lan`/`.home` names and single-label host names. */
    @JvmStatic
    fun isLocalHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = url.trim().removePrefix("http://").removePrefix("https://").substringBefore('/').substringBefore(':').lowercase()
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home") || host.endsWith(".internal")) return true
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { p -> p.toIntOrNull()?.let { it in 0..255 } == true }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31) || (a == 169 && b == 254)
        }
        return !host.contains('.') && !host.contains(':')
    }
}
