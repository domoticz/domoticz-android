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
}

/** A route of a VPN; [unicast] is false for a throw or unreachable route, and for one of an unknown kind. */
class TunnelRoute(val to: Prefix, val unicast: Boolean)

/** A network beside a VPN, with what tells which one carries what goes past it. */
class PhysicalLink<T>(val network: T, val local: Boolean, val validated: Boolean)

object Tunnel {
    /**
     * Whether what is sent to [ip] goes into the VPN. The longest route which holds it decides. [own] are the
     * addresses of the VPN itself: without one of the family, Android blocks or bypasses that family. [connected] is
     * what is reachable directly on the other networks, null when those are not known: a VPN may let that pass it by
     * ("allow LAN"), which Android does not tell, so there only a route at least as exact counts.
     */
    fun carries(ip: ByteArray, routes: List<TunnelRoute>, own: List<Prefix>, connected: List<Prefix>?): Boolean {
        if (connected == null || own.none { it.sameFamily(ip) }) return false
        val matching = routes.filter { it.to.holds(ip) }
        val longest = matching.maxOfOrNull { it.to.length } ?: return false
        if (!matching.filter { it.to.length == longest }.all { it.unicast }) return false
        return connected.none { it.holds(ip) && it.length > longest }
    }

    /**
     * The network which carries what does not go into the VPN: the only one, or the only cable or Wi-Fi when that
     * has internet, as it then goes before mobile data. Null when that cannot be told.
     */
    fun <T> underlying(links: List<PhysicalLink<T>>): T? =
        links.singleOrNull()?.network ?: links.singleOrNull { it.local }?.takeIf { it.validated }?.network
}
