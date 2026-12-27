package nl.hnogames.domoticz.sensors

/** The first [length] bits of an address. */
class Prefix(private val address: ByteArray, val length: Int) {
    /** Whether [ip], of the same family, begins with them. */
    fun holds(ip: ByteArray): Boolean {
        if (ip.size != address.size || length !in 0..ip.size * 8) return false
        return (0 until length).all { bit ->
            val mask = 0x80 ushr (bit % 8)
            ip[bit / 8].toInt() and mask == address[bit / 8].toInt() and mask
        }
    }

    fun sameFamily(ip: ByteArray) = ip.size == address.size

    /** Whether every address which begins with these bits also begins with those of [range]. */
    fun inside(range: Prefix) = length >= range.length && range.holds(address)
}

/** A route of a VPN; [unicast] is false for a throw or unreachable route, and null when the kind is not known. */
class TunnelRoute(val to: Prefix, val unicast: Boolean?)

/**
 * What a VPN does with an address: it leads home; else it may still take it, or that cannot be told; or what is sent
 * there goes past the VPN.
 */
enum class VpnRoute { CARRIES_HOME, HOLDS, PAST }

/** A network beside a VPN, with what tells which one carries what goes past it. */
class PhysicalLink<T>(val network: T, val local: Boolean, val validated: Boolean)

object Tunnel {
    /** The ranges for private networks, those of carriers and of mesh VPNs, and the local ones of IPv6. */
    private val PRIVATE = listOf(
        Prefix(byteArrayOf(10, 0, 0, 0), 8),
        Prefix(byteArrayOf(172.toByte(), 16, 0, 0), 12),
        Prefix(byteArrayOf(192.toByte(), 168.toByte(), 0, 0), 16),
        Prefix(byteArrayOf(100, 64, 0, 0), 10),
        Prefix(ByteArray(16).also { it[0] = 0xfc.toByte() }, 7),
    )

    /**
     * Whether what is sent to [ip] goes into a VPN to a private network. The longest route which holds it decides,
     * and it has to lie wholly in one of the private ranges: a default or other broad route is also that of a
     * commercial or blocking VPN, which cannot be told from one to home. [own] are the
     * addresses of the VPN itself: without one of the family, Android blocks or bypasses that family. [connected] is
     * what is reachable directly on the other networks, null when those are not known: a VPN may let that pass it by
     * ("allow LAN"), which Android does not tell, so there only a route at least as exact counts.
     */
    fun carries(ip: ByteArray, routes: List<TunnelRoute>, own: List<Prefix>, connected: List<Prefix>?): Boolean {
        if (connected == null || own.none { it.sameFamily(ip) }) return false
        val matching = routes.filter { it.to.holds(ip) }
        val longest = matching.maxOfOrNull { it.to.length } ?: return false
        val best = matching.filter { it.to.length == longest }
        if (!best.all { route -> route.unicast == true && PRIVATE.any { route.to.inside(it) } }) return false
        return connected.none { it.holds(ip) && it.length > longest }
    }

    /** [routes] is null when those of the VPN cannot be read. The rest is as for [carries]. */
    fun route(ip: ByteArray, routes: List<TunnelRoute>?, own: List<Prefix>, connected: List<Prefix>?): VpnRoute = when {
        routes == null -> VpnRoute.HOLDS
        carries(ip, routes, own, connected) -> VpnRoute.CARRIES_HOME
        routes.any { it.unicast != false && it.to.holds(ip) } -> VpnRoute.HOLDS
        else -> VpnRoute.PAST
    }

    /**
     * The network which carries what does not go into the VPN: the only one, or the only cable or Wi-Fi when that
     * has internet, as it then goes before mobile data. Null when that cannot be told.
     */
    fun <T> underlying(links: List<PhysicalLink<T>>): T? =
        links.singleOrNull()?.network ?: links.singleOrNull { it.local }?.takeIf { it.validated }?.network
}
