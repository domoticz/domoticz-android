package nl.hnogames.domoticz.triggers

import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo

/**
 * Which stored entry a firing point acts on when several could. The rules differ per kind; these are the ones the
 * firing points always had. Wi-Fi ([WifiTransition]), Bluetooth ([BluetoothMatch]) and speech have their own.
 */
object TriggerMatch {
    /** The last entry with the tag id; null when there is none, or that one is switched off. */
    @JvmStatic
    fun nfc(entries: List<NFCInfo>, tagId: String): NFCInfo? = entries.lastOrNull { tagId == it.id }?.takeIf { it.isEnabled }

    /** The first beacon with the region's name, switched on or not. */
    @JvmStatic
    fun beacon(entries: List<BeaconInfo>, name: String?): BeaconInfo? = entries.firstOrNull { it.name!!.equals(name) }

    /** The first place with the geofence request id, switched on or not. */
    @JvmStatic
    fun place(entries: List<LocationInfo>, id: Int): LocationInfo? = entries.firstOrNull { it.id == id }
}
