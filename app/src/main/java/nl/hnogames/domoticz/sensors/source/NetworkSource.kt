package nl.hnogames.domoticz.sensors.source

import java.net.InetAddress

/** The Wi-Fi connection, without what would say where the phone is. */
class WifiRaw(val linkSpeed: Int, val frequency: Int, val rssi: Int)

/** Radios, addresses and the car. Each is null when the phone cannot tell it. */
interface NetworkSource {
    fun bluetoothOn(): Boolean? = null

    fun wifiOn(): Boolean? = null

    fun wifi(): WifiRaw? = null

    /** The addresses of the network in use. */
    fun addresses(): List<InetAddress>? = null

    fun operatorName(): String? = null

    fun mobileDataOn(): Boolean? = null

    fun dataRoamingOn(): Boolean? = null

    /** The strength of each mobile radio which reports one, in dBm. */
    fun mobileSignals(): List<Int>? = null

    /** A CarConnection type. */
    fun carConnection(): Int? = null
}
