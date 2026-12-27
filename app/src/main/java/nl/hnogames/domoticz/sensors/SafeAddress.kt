package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.permissions.LocalNetwork
import nl.hnogames.domoticzapi.Utils.PlainHttpGuard
import nl.hnogames.domoticzapi.Utils.PlainHttpRefusedException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Whether a private value may go to an address. */
enum class AddressVerdict { SAFE, NOT_SECURE, UNKNOWN, NOT_HOME, NO_HOME_WIFI }

/**
 * https always. Over http only when every address of the host is a local one (a name proves nothing by itself), and
 * only on the home network: elsewhere the same local address can be anyone's. This blocks while the name is looked
 * up, so not for the main thread.
 */
object SafeAddress {
    const val LOOKUP_MS = 5_000L

    private val lookups = Executors.newCachedThreadPool { Thread(it, "sensor-lookup").apply { isDaemon = true } }

    /** All addresses of [host]; throws when that takes longer than [timeout]. */
    fun lookUp(
        host: String,
        timeout: Long = LOOKUP_MS,
        resolve: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) },
    ): Array<InetAddress> {
        val answer = lookups.submit<Array<InetAddress>> { resolve(host) }
        return try {
            answer.get(timeout, TimeUnit.MILLISECONDS)
        } finally {
            answer.cancel(true)
        }
    }

    /** [origin] is scheme, host and port, as [VirtualDevices.origin] gives it. */
    fun check(
        origin: String?,
        home: () -> HomeVerdict,
        resolve: (String) -> Array<InetAddress> = { lookUp(it) },
    ): AddressVerdict {
        val url = origin?.let { runCatching { URL(it) }.getOrNull() } ?: return AddressVerdict.UNKNOWN
        if (url.protocol == "https") return AddressVerdict.SAFE
        if (url.protocol != "http" || url.host.isEmpty()) return AddressVerdict.UNKNOWN
        val addresses = runCatching { resolve(url.host) }.getOrNull()
        if (addresses.isNullOrEmpty()) return AddressVerdict.UNKNOWN
        if (!allLocal(addresses)) return AddressVerdict.NOT_SECURE
        return when (home()) {
            HomeVerdict.HOME -> AddressVerdict.SAFE
            HomeVerdict.AWAY -> AddressVerdict.NOT_HOME
            HomeVerdict.NOT_SET -> AddressVerdict.NO_HOME_WIFI
        }
    }

    /**
     * The check once more at the moment of connecting. The name is resolved once, and the connection is made to the
     * address which is given back here.
     */
    fun guard(
        home: () -> HomeVerdict,
        resolve: (String) -> Array<InetAddress> = { lookUp(it) },
    ) = PlainHttpGuard { host ->
        val addresses = runCatching { resolve(host) }.getOrNull()
        if (addresses.isNullOrEmpty() || !allLocal(addresses) || home() != HomeVerdict.HOME) {
            throw PlainHttpRefusedException()
        }
        addresses.firstOrNull { it is Inet4Address } ?: addresses.first()
    }

    private fun allLocal(addresses: Array<InetAddress>) = addresses.all { LocalNetwork.isLocalAddress(it.address) }
}
