package nl.hnogames.domoticz.permissions

import android.content.Context
import android.os.Handler
import android.os.Looper
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.ServerInfo
import java.net.InetAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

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
     * Like [usesLocalNetwork] but also resolves host names (off the main thread, one shared deadline, cached).
     * [callback] is always called on the main thread, exactly once.
     */
    @JvmStatic
    fun usesLocalNetworkAsync(server: ServerInfo?, callback: java.util.function.Consumer<Boolean>) {
        if (server == null) return callback.accept(false)
        if (usesLocalNetwork(server)) return callback.accept(true)
        val hosts = listOf(server.getLocalServerUrl(), server.getRemoteServerUrl()).mapNotNull { hostOf(it) }.distinct()
        val main = Handler(Looper.getMainLooper())
        val done = AtomicBoolean(false)
        var timeout: Runnable? = null
        val finish = { result: Boolean ->
            if (done.compareAndSet(false, true)) {
                timeout?.let { main.removeCallbacks(it) }
                callback.accept(result)
            }
        }
        if (hosts.isEmpty()) return finish(false)
        val remaining = AtomicInteger(hosts.size)
        timeout = Runnable { finish(false) }
        main.postDelayed(timeout, RESOLVE_TIMEOUT_MS)
        for (host in hosts) {
            lookup(host).whenComplete { local, _ ->
                main.post {
                    if (local == true) finish(true)
                    else if (remaining.decrementAndGet() == 0) finish(false)
                }
            }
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
    internal const val FAILURE_TTL_MS = 15 * 1000L
    private val resolver = ThreadPoolExecutor(0, 4, 10, TimeUnit.SECONDS, LinkedBlockingQueue(16)) { r ->
        Thread(r, "localnet-resolve").apply { isDaemon = true }
    }
    private class Entry(val local: Boolean, val expiresAt: Long)

    private val resolveCache = ConcurrentHashMap<String, Entry>()
    private val inFlight = ConcurrentHashMap<String, CompletableFuture<Boolean>>()

    /** Injectable for tests. */
    @JvmField
    @Volatile
    internal var clock: () -> Long = System::currentTimeMillis

    /** Injectable for tests. */
    @JvmField
    @Volatile
    internal var resolveHost: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }

    /** A cached answer that has not expired, or null. */
    internal fun cached(host: String): Boolean? {
        val e = resolveCache[host] ?: return null
        return if (clock() < e.expiresAt) e.local else null
    }

    /** Successful lookups are cached for [CACHE_TTL_MS], failures (timeout, unknown host) only for [FAILURE_TTL_MS]. */
    internal fun cachePut(host: String, local: Boolean, success: Boolean) {
        resolveCache[host] = Entry(local, clock() + if (success) CACHE_TTL_MS else FAILURE_TTL_MS)
    }

    internal fun clearCache() {
        resolveCache.clear()
    }

    /** One shared in-flight lookup per host; completes with false on failure. Never throws. */
    private fun lookup(host: String): CompletableFuture<Boolean> {
        if (isIpLiteral(host)) return CompletableFuture.completedFuture(false)
        cached(host)?.let { return CompletableFuture.completedFuture(it) }
        val mine = CompletableFuture<Boolean>()
        val existing = inFlight.putIfAbsent(host, mine)
        if (existing != null) return existing
        try {
            resolver.execute {
                var local = false
                try {
                    local = resolveHost(host).any { isLocalAddress(it.address) }
                    cachePut(host, local, success = true)
                } catch (e: Exception) {
                    cachePut(host, false, success = false)
                } finally {
                    inFlight.remove(host, mine)
                    mine.complete(local)
                }
            }
        } catch (e: RejectedExecutionException) {
            inFlight.remove(host, mine)
            mine.complete(false)
        }
        return mine
    }

    /** Sync fast path only: literals, local suffixes, single labels, and a cached earlier resolution. Never blocks. */
    @JvmStatic
    fun isLocalHost(url: String?): Boolean {
        val host = hostOf(url) ?: return false
        if (isLocalLiteralOrName(host)) return true
        return cached(host) == true
    }

    /** [isLocalHost] plus a DNS lookup for other host names. Blocks (up to a short timeout): call off the main thread. */
    @JvmStatic
    fun isLocalHostResolved(url: String?): Boolean {
        val host = hostOf(url) ?: return false
        if (isLocalLiteralOrName(host)) return true
        if (isIpLiteral(host)) return false
        return try {
            lookup(host).get(RESOLVE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            false
        }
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
        }.substringBefore('%').lowercase().trimEnd('.')
        return host.ifEmpty { null }
    }

    /** What is left of an IPv6 literal after brackets and zone id are stripped. */
    internal val IPV6_LITERAL = Regex("^[0-9a-fA-F:.%]+$")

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

    /** An address in numbers which is not a local one: that can be told without a lookup. */
    fun isPublicLiteral(host: String): Boolean = isIpLiteral(host) && !isLocalLiteralOrName(host)

    /** Literals (IPv4/IPv6), `localhost`, local suffixes and single-label names. No DNS. */
    @JvmStatic
    fun isLocalLiteralOrName(host: String): Boolean {
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home") || host.endsWith(".internal")) return true
        parseIpv4(host)?.let { return isLocalAddress(it) }
        if (host.contains(':')) {
            // Only hex digits, colons, dots: a literal, so getByName cannot do a lookup
            if (!IPV6_LITERAL.matches(host)) return false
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
