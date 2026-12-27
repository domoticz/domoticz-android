package nl.hnogames.domoticz.sensors

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.HomeNetwork
import nl.hnogames.domoticzapi.Utils.PhoneConnectionUtil

/** How the phone is connected now. [wifiName] is as Android gives it, and only there on Wi-Fi. Never logged. */
class PhoneNetwork(
    val vpn: Boolean = false,
    val ethernet: Boolean = false,
    val wifiName: () -> String? = { null },
)

enum class HomeVerdict { HOME, AWAY, NOT_SET }

/** Whether the phone is where a local address of the server is the user's own. */
object HomeConnection {
    /** A cable or a VPN counts as home. On Wi-Fi only one of the server's home networks does. */
    fun decide(network: PhoneNetwork, homeNames: Set<String>?): HomeVerdict = when {
        network.vpn || network.ethernet -> HomeVerdict.HOME
        homeNames.isNullOrEmpty() -> HomeVerdict.NOT_SET
        HomeNetwork.isHomeName(homeNames, network.wifiName()) -> HomeVerdict.HOME
        else -> HomeVerdict.AWAY
    }

    fun of(context: Context, server: ServerInfo): HomeVerdict =
        decide(network(context.applicationContext), server.localServerSsid)

    private fun network(context: Context): PhoneNetwork {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return PhoneNetwork()
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return PhoneNetwork()
        return PhoneNetwork(
            vpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
            ethernet = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            wifiName = {
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    runCatching { PhoneConnectionUtil(context).currentSsid }.getOrNull()
                } else {
                    null
                }
            },
        )
    }
}
