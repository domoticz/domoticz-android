package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.permissions.LocalNetwork
import java.net.InetAddress
import java.net.URL

/** Whether a private value may go to an address. */
enum class AddressVerdict { SAFE, NOT_SECURE, UNKNOWN }

/**
 * https always. Over http only when every address of the host is a local one: a name proves nothing by itself. This
 * blocks while the name is looked up, so not for the main thread.
 */
object SafeAddress {
    /** [origin] is scheme, host and port, as [VirtualDevices.origin] gives it. */
    fun check(origin: String?, resolve: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }): AddressVerdict {
        val url = origin?.let { runCatching { URL(it) }.getOrNull() } ?: return AddressVerdict.UNKNOWN
        if (url.protocol == "https") return AddressVerdict.SAFE
        if (url.protocol != "http" || url.host.isEmpty()) return AddressVerdict.UNKNOWN
        val addresses = runCatching { resolve(url.host) }.getOrNull()
        if (addresses.isNullOrEmpty()) return AddressVerdict.UNKNOWN
        return if (addresses.all { LocalNetwork.isLocalAddress(it.address) }) {
            AddressVerdict.SAFE
        } else {
            AddressVerdict.NOT_SECURE
        }
    }
}
