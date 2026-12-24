package nl.hnogames.domoticz.routines

import nl.hnogames.domoticz.containers.BluetoothInfo

/**
 * Which stored Bluetooth entry belongs to the device that just connected or disconnected.
 *
 * A new entry stores the device address as its id. An entry saved by the old screen has the device name as its id (the
 * address only when the device had no name) and no address: it keeps matching by name, as before. An entry that has an
 * address is never matched by name, so a device that only shares a name with a paired one does not fire it.
 */
object BluetoothMatch {
    private val ADDRESS = Regex("^[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}$")

    /** True when [text] has the form of a Bluetooth address (six hex pairs, colon separated). */
    @JvmStatic
    fun isAddress(text: String?): Boolean = text != null && ADDRESS.matches(text)

    /** The address a stored entry is bound to (its id when that is an address), or null for an old entry that has only a name. */
    @JvmStatic
    fun storedAddress(id: String?): String? = id?.trim()?.takeIf { isAddress(it) }

    /**
     * True when the stored entry ([storedId], [storedName]) is the device with [deviceAddress] and [deviceName].
     * With a stored address only the address counts (ignoring case). Without one the old rule applies: the stored id or
     * name equals the device name or address.
     */
    @JvmStatic
    fun matches(storedId: String?, storedName: String?, deviceAddress: String?, deviceName: String?): Boolean {
        val address = storedAddress(storedId)
        if (address != null) return deviceAddress != null && address.equals(deviceAddress.trim(), ignoreCase = true)
        return sequenceOf(storedName, storedId).filterNotNull().any { it == deviceName || it == deviceAddress }
    }

    /**
     * The entry to run for a device: an entry bound to its address wins over an old name-only entry; of several equal
     * matches the last one is used (as before). Null when none matches.
     */
    @JvmStatic
    fun find(entries: List<BluetoothInfo>, deviceAddress: String?, deviceName: String?): BluetoothInfo? {
        val hits = entries.filter { matches(it.id, it.name, deviceAddress, deviceName) }
        return hits.lastOrNull { storedAddress(it.id) != null } ?: hits.lastOrNull()
    }
}
