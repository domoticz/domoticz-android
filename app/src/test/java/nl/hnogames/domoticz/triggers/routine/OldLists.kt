package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.triggers.BluetoothMatch
import nl.hnogames.domoticz.triggers.WifiFacts
import nl.hnogames.domoticz.triggers.WifiPlan
import nl.hnogames.domoticz.triggers.WifiPrimary
import nl.hnogames.domoticz.triggers.WifiTransition

/** [current] is the stored entry of the joined network, [previous] the remembered copy of the one switched on last. */
data class OldWifiStart(val current: WifiInfo?, val previous: WifiInfo?, val plan: WifiPlan) {
    val newLast: WifiInfo? get() = if (plan.primary == WifiPrimary.CURRENT_ON) current else null
}

/**
 * How the removed firing points picked an entry of the old trigger lists: what the conversion to routines is compared
 * with. A list is null when it was never saved.
 */
class OldLists(
    private val nfc: List<NFCInfo>? = null,
    private val qr: List<QRCodeInfo>? = null,
    private val wifi: List<WifiInfo>? = null,
    private val bluetooth: List<BluetoothInfo>? = null,
    private val beacons: List<BeaconInfo>? = null,
    private val places: List<LocationInfo>? = null,
    private val speech: List<SpeechInfo>? = null,
) {
    fun nfc(tagId: String): NFCInfo? = nfc?.lastOrNull { tagId == it.id }?.takeIf { it.isEnabled }

    /** Switched on or not. */
    fun qr(code: String?): QRCodeInfo? = if (code.isNullOrEmpty()) null else qr?.lastOrNull { it.id == code }

    fun wifi(ssid: String, remembered: WifiInfo?): OldWifiStart? {
        val networks = wifi ?: return null
        val current = networks.lastOrNull { it.ssid == ssid }
        val plan = WifiTransition.plan(
            current?.let { WifiFacts(it.ssid, it.isEnabled) }, remembered?.let { WifiFacts(it.ssid, it.isEnabled) },
        )
        return OldWifiStart(current, remembered, plan)
    }

    fun bluetooth(address: String?, name: String?): BluetoothInfo? =
        bluetooth?.let { BluetoothMatch.find(it, address, name) }?.takeIf { it.isEnabled }

    /** Switched on or not. */
    fun beacon(name: String?): BeaconInfo? = beacons?.firstOrNull { it.name!!.equals(name) }

    fun place(id: Int): LocationInfo? = places?.firstOrNull { it.id == id }?.takeIf { it.enabled }

    fun phrases(): List<SpeechInfo>? = speech
}
