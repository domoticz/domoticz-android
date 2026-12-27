package nl.hnogames.domoticz.sensors.source

import java.net.InetAddress

/** The Wi-Fi connection, without what would say where the phone is. */
class WifiRaw(val linkSpeed: Int, val frequency: Int, val rssi: Int)

/** An address of the phone with the flags Linux keeps of it. */
class HostAddress(val address: InetAddress, val flags: Int = 0)

/** Radios, addresses and the car. Each is null when the phone cannot tell it. */
interface NetworkSource {
    fun bluetoothOn(): Boolean? = null

    fun wifiOn(): Boolean? = null

    fun wifi(): WifiRaw? = null

    /** The addresses of the network in use. */
    fun addresses(): List<HostAddress>? = null

    fun operatorName(): String? = null

    fun mobileDataOn(): Boolean? = null

    fun dataRoamingOn(): Boolean? = null

    /** The strength of each mobile radio which reports one, in dBm. */
    fun mobileSignals(): List<Int>? = null

    /** A CarConnection type. */
    fun carConnection(): Int? = null

    /** How many Bluetooth devices are connected. */
    fun bluetoothDevices(): Int? = null

    /** Whether this app is scanning for beacons. */
    fun beaconScanning(): Boolean? = null

    /** A TelephonyManager.NETWORK_TYPE_* of mobile data. */
    fun dataNetworkType(): Int? = null

    /** The operator of the SIM in the second slot, empty when there is no SIM. */
    fun secondSimOperator(): String? = null

    /** A TelephonyManager.CALL_STATE_* over all SIMs. */
    fun callState(): Int? = null
}
