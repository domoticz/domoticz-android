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

enum class HomeVerdict { HOME, AWAY, NOT_SET }

/** The verdict for one address, and the network to connect through when that may be chosen. */
class HomeCheck(val verdict: HomeVerdict, val via: PlainHttpGuard.Via? = null)

/** Whether the phone is where a local address of the server is the user's own. */
object HomeConnection {
    /** A cable, or a VPN which carries the address, counts as home. On Wi-Fi only one of the home networks does. */
    fun decide(network: PhoneNetwork, homeNames: Set<String>?): HomeVerdict = when {
        network.tunnel || network.ethernet -> HomeVerdict.HOME
        homeNames.isNullOrEmpty() -> HomeVerdict.NOT_SET
        HomeNetwork.isHomeName(homeNames, network.wifiName()) -> HomeVerdict.HOME
        else -> HomeVerdict.AWAY
    }

    fun of(context: Context, server: ServerInfo, address: InetAddress): HomeCheck {
        val app = context.applicationContext
        val manager = app.getSystemService(ConnectivityManager::class.java)
        // what cannot be read is not home
        val (network, through) = runCatching { look(app, manager!!, address) }.getOrDefault(PhoneNetwork() to null)
        return HomeCheck(
            decide(network, server.localServerSsid),
            through?.let { bound ->
                PlainHttpGuard.Via { url, proxy -> bound.openConnection(url, proxy) as HttpURLConnection }
            },
        )
    }

    /**
     * The connection is bound to the network which was looked at. Not when a VPN is there and does not carry the
     * address: binding past it could take the request out of the tunnel after all.
     */
    private fun look(context: Context, manager: ConnectivityManager, address: InetAddress): Pair<PhoneNetwork, Network?> {
        val active = manager.activeNetwork ?: return PhoneNetwork() to null
        val capabilities = manager.getNetworkCapabilities(active) ?: return PhoneNetwork() to null
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return plain(context, capabilities) to active

        @Suppress("DEPRECATION")
        val others = manager.allNetworks.mapNotNull { network ->
            manager.getNetworkCapabilities(network)
                ?.takeUnless { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
                ?.let { network to it }
        }
        val carried = runCatching {
            val tunnel = manager.getLinkProperties(active)!!
            val connected = others.map { connected(manager.getLinkProperties(it.first)!!) }
            Tunnel.carries(
                address.address,
                tunnel.routes.map { TunnelRoute(prefix(it), unicast(it)) },
                tunnel.linkAddresses.map { Prefix(it.address.address, it.prefixLength) },
                if (connected.isEmpty()) null else connected.flatten(),
            )
        }.getOrDefault(false)
        if (carried) return PhoneNetwork(tunnel = true) to active

        val underlying = Tunnel.underlying(
            others.filter { it.second.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) }.map {
                PhysicalLink(
                    it.second,
                    local = it.second.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        it.second.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
                    validated = it.second.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                )
            },
        )
        return (underlying?.let { plain(context, it) } ?: PhoneNetwork()) to null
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

    /** Before Android 13 a VPN has no throw routes, and the kind of a route cannot be asked. */
    private fun unicast(route: RouteInfo) =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || route.type == RouteInfo.RTN_UNICAST

    private fun connected(link: LinkProperties): List<Prefix> =
        link.linkAddresses.map { Prefix(it.address.address, it.prefixLength) } +
            link.routes.map(::prefix).filter { it.length > 0 }
}
