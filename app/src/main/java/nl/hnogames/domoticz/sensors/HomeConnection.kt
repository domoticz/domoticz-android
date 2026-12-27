package nl.hnogames.domoticz.sensors

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.RouteInfo
import android.net.wifi.WifiManager
import android.os.Build
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.HomeNetwork
import nl.hnogames.domoticzapi.Utils.PlainHttpGuard
import java.net.HttpURLConnection
import java.net.InetAddress

/**
 * How the phone reaches one address. [tunnel] is true when a VPN carries it; else [ethernet] and [wifiName] are of the
 * network which does. The name is as Android gives it, and only there on Wi-Fi. Never logged.
 */
class PhoneNetwork(
    val tunnel: Boolean = false,
    val ethernet: Boolean = false,
    val wifiName: () -> String? = { null },
)

/** VPN: one is on which takes the address without being known to lead home. */
enum class HomeVerdict { HOME, AWAY, NOT_SET, VPN }

/** The verdict for one address, and the network to connect through when that may be chosen. */
class HomeCheck(val verdict: HomeVerdict, val via: PlainHttpGuard.Via? = null)

/** The verdict, and the network to bind the connection to; null to leave that to the system. */
class HomeChoice<T>(val verdict: HomeVerdict, val via: T? = null)

/** Whether the phone is where a local address of the server is the user's own. */
object HomeConnection {
    /** A cable, or a VPN which carries the address, counts as home. On Wi-Fi only one of the home networks does. */
    fun decide(network: PhoneNetwork, homeNames: Set<String>?): HomeVerdict = when {
        network.tunnel || network.ethernet -> HomeVerdict.HOME
        homeNames.isNullOrEmpty() -> HomeVerdict.NOT_SET
        HomeNetwork.isHomeName(homeNames, network.wifiName()) -> HomeVerdict.HOME
        else -> HomeVerdict.AWAY
    }

    /**
     * [vpn] is what the VPN does with the address, null without one; [active] is the default network and [underlying]
     * the one beside the VPN, null when that cannot be told.
     *
     * Past a VPN the connection is not bound, though the network could change before it is made: Android refuses to
     * bind past a VPN which does not allow that, which apps cannot ask, so nothing would be sent at all.
     */
    fun <T : Any> choose(
        vpn: VpnRoute?,
        active: T,
        underlying: T?,
        homeNames: Set<String>?,
        look: (T) -> PhoneNetwork,
    ): HomeChoice<T> = when (vpn) {
        null -> HomeChoice(decide(look(active), homeNames), active)
        VpnRoute.CARRIES_HOME -> HomeChoice(decide(PhoneNetwork(tunnel = true), homeNames), active)
        VpnRoute.HOLDS -> HomeChoice(HomeVerdict.VPN)
        VpnRoute.PAST -> HomeChoice(decide(underlying?.let(look) ?: PhoneNetwork(), homeNames))
    }

    fun of(context: Context, server: ServerInfo, address: InetAddress): HomeCheck {
        val app = context.applicationContext
        val manager = app.getSystemService(ConnectivityManager::class.java)
        // what cannot be read is not home
        val choice = runCatching { look(app, manager!!, address, server.localServerSsid) }
            .getOrElse { HomeChoice(decide(PhoneNetwork(), server.localServerSsid)) }
        return HomeCheck(
            choice.verdict,
            choice.via?.let { bound ->
                PlainHttpGuard.Via { url, proxy -> bound.openConnection(url, proxy) as HttpURLConnection }
            },
        )
    }

    private fun look(
        context: Context,
        manager: ConnectivityManager,
        address: InetAddress,
        homeNames: Set<String>?,
    ): HomeChoice<Network> {
        fun nothing() = HomeChoice<Network>(decide(PhoneNetwork(), homeNames))
        val active = manager.activeNetwork ?: return nothing()
        val capabilities = manager.getNetworkCapabilities(active) ?: return nothing()
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            return choose(null, active, null, homeNames) { plain(context, capabilities) }
        }

        @Suppress("DEPRECATION")
        val others = manager.allNetworks.mapNotNull { network ->
            manager.getNetworkCapabilities(network)
                ?.takeUnless { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
                ?.let { network to it }
        }
        val tunnel = runCatching { manager.getLinkProperties(active) }.getOrNull()
        val connected = runCatching {
            others.map { connected(manager.getLinkProperties(it.first)!!) }.takeIf { it.isNotEmpty() }?.flatten()
        }.getOrNull()
        val vpn = Tunnel.route(
            address.address,
            runCatching { tunnel?.routes?.map { TunnelRoute(prefix(it), unicast(it)) } }.getOrNull(),
            tunnel?.linkAddresses.orEmpty().map { Prefix(it.address.address, it.prefixLength) },
            connected,
        )
        val underlying = Tunnel.underlying(
            others.filter { it.second.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) }.map {
                PhysicalLink(
                    it,
                    local = it.second.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        it.second.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
                    validated = it.second.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                )
            },
        )
        return choose(vpn, active to capabilities, underlying, homeNames) { plain(context, it.second) }
            .let { HomeChoice(it.verdict, it.via?.first) }
    }

    private fun plain(context: Context, capabilities: NetworkCapabilities) = PhoneNetwork(
        ethernet = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
        wifiName = {
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) wifiName(context) else null
        },
    )

    /** Asked from Wi-Fi itself: with a VPN the active network is not the Wi-Fi. */
    @Suppress("DEPRECATION")
    private fun wifiName(context: Context): String? =
        runCatching { context.getSystemService(WifiManager::class.java)?.connectionInfo?.ssid }.getOrNull()

    private fun prefix(route: RouteInfo) = Prefix(route.destination.address.address, route.destination.prefixLength)

    /**
     * Null for a kind which is not known. Before Android 13 it cannot be asked, but a VPN then has no other routes
     * than unicast ones and unreachable default ones, which are too broad to count as a way home.
     */
    private fun unicast(route: RouteInfo): Boolean? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return routeCarries(route.type)
    }

    /** Whether a route of this RouteInfo.RTN_* kind carries what it holds; null for a kind which is not known. */
    internal fun routeCarries(type: Int): Boolean? = when (type) {
        RouteInfo.RTN_UNICAST -> true
        RouteInfo.RTN_THROW, RouteInfo.RTN_UNREACHABLE -> false
        else -> null
    }

    private fun connected(link: LinkProperties): List<Prefix> =
        link.linkAddresses.map { Prefix(it.address.address, it.prefixLength) } +
            link.routes.map(::prefix).filter { it.length > 0 }
}
