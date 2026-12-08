package nl.hnogames.domoticz.permissions

import android.content.Context
import android.os.Handler
import android.os.Looper
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.ServerInfo
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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

    /**
     * Like [usesLocalNetwork] but also resolves host names (off the main thread, short timeout, cached).
     * [callback] is always called on the main thread.
     */
    @JvmStatic
    fun usesLocalNetworkAsync(server: ServerInfo?, callback: java.util.function.Consumer<Boolean>) {
        val main = Handler(Looper.getMainLooper())
        if (server == null) return callback.accept(false)
        if (usesLocalNetwork(server)) return callback.accept(true)
        val urls = listOf(server.getLocalServerUrl(), server.getRemoteServerUrl())
        resolver.execute {
            val result = urls.any { isLocalHostResolved(it) }
            main.post { callback.accept(result) }
        }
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

    private const val RESOLVE_TIMEOUT_MS = 2000L
    private const val CACHE_TTL_MS = 5 * 60 * 1000L
    private val resolver = Executors.newCachedThreadPool { r -> Thread(r, "localnet-resolve").apply { isDaemon = true } }
    private val resolveCache = ConcurrentHashMap<String, Pair<Boolean, Long>>()

    /** Sync fast path only: literals, local suffixes, single labels, and a cached earlier resolution. Never blocks. */
    @JvmStatic
    fun isLocalHost(url: String?): Boolean {
        val host = hostOf(url) ?: return false
        if (isLocalLiteralOrName(host)) return true
        return resolveCache[host]?.takeIf { System.currentTimeMillis() - it.second < CACHE_TTL_MS }?.first == true
    }

    /** [isLocalHost] plus a DNS lookup for other host names. Blocks (up to a short timeout): call off the main thread. */
    @JvmStatic
    fun isLocalHostResolved(url: String?): Boolean {
        val host = hostOf(url) ?: return false
        if (isLocalLiteralOrName(host)) return true
        if (isIpLiteral(host)) return false
        val cached = resolveCache[host]
        if (cached != null && System.currentTimeMillis() - cached.second < CACHE_TTL_MS) return cached.first
        val future = resolver.submit<Boolean> { InetAddress.getAllByName(host).any { isLocalAddress(it.address) } }
        val result = try {
            future.get(RESOLVE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            future.cancel(true)
            false
        }
        resolveCache[host] = result to System.currentTimeMillis()
        return result
    }

    /** The lower-case host of a URL or `host[:port]`, without scheme, credentials, port, brackets and IPv6 zone id. */
    @JvmStatic
    fun hostOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        var rest = url.trim().substringAfter("://")
        rest = rest.substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
        val host = when {
            rest.startsWith("[") -> rest.substring(1).substringBefore(']')
            rest.count { it == ':' } > 1 -> rest // bare IPv6 literal
            else -> rest.substringBefore(':')
        }.substringBefore('%').lowercase()
        return host.ifEmpty { null }
    }

    private fun parseIpv4(host: String): ByteArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = ByteArray(4)
        for (i in 0..3) {
            val v = parts[i].takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull()?.takeIf { it in 0..255 } ?: return null
            out[i] = v.toByte()
        }
        return out
    }

    private fun isIpLiteral(host: String) = host.contains(':') || parseIpv4(host) != null

    /** Literals (IPv4/IPv6), `localhost`, local suffixes and single-label names. No DNS. */
    @JvmStatic
    fun isLocalLiteralOrName(host: String): Boolean {
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home") || host.endsWith(".internal")) return true
        parseIpv4(host)?.let { return isLocalAddress(it) }
        if (host.contains(':')) {
            // Only ever a literal here, so this does not do a lookup
            val bytes = runCatching { InetAddress.getByName(host).address }.getOrNull() ?: return false
            return isLocalAddress(bytes)
        }
        return !host.contains('.')
    }

    /** RFC1918, loopback, link-local, CGNAT 100.64/10 (IPv4); ::1, fc00::/7, fe80::/10 (IPv6). */
    @JvmStatic
    fun isLocalAddress(b: ByteArray): Boolean {
        if (b.size == 4) {
            val a = b[0].toInt() and 0xff
            val c = b[1].toInt() and 0xff
            return a == 10 || a == 127 || (a == 192 && c == 168) || (a == 172 && c in 16..31) ||
                    (a == 169 && c == 254) || (a == 100 && c in 64..127)
        }
        if (b.size == 16) {
            val first = b[0].toInt() and 0xff
            val second = b[1].toInt() and 0xff
            if (first and 0xfe == 0xfc) return true
            if (first == 0xfe && (second and 0xc0) == 0x80) return true
            return b.take(15).all { it == 0.toByte() } && b[15] == 1.toByte()
        }
        return false
    }
}
