package nl.hnogames.domoticz.sensors.source

import nl.hnogames.domoticz.sensors.SensorReading
import nl.hnogames.domoticz.sensors.SensorText
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import kotlin.math.roundToLong

/** Raw values of the radios, the car and the listener sensors to readings. Null for what cannot be told. */
object NetworkMapping {
    /** The steps which the phone counted since it was restarted. */
    fun steps(count: Float): SensorReading? =
        if (count.isFinite() && count >= 0) SensorReading.Whole(count.toLong()) else null

    /** The beacon service stays bound with Bluetooth switched off, when nothing is scanned. */
    fun scans(bound: Boolean, bluetoothOn: Boolean?): Boolean = bound && bluetoothOn == true

    /** IFA_F_TEMPORARY and IFA_F_DEPRECATED of Linux. */
    private const val TEMPORARY = 0x01
    private const val DEPRECATED = 0x20

    /** What WifiInfo gives without a connection. */
    private const val NO_RSSI = -127

    fun wifiSpeed(wifi: WifiRaw): SensorReading? =
        wifi.linkSpeed.takeIf { it > 0 }?.let { SensorReading.Whole(it.toLong()) }

    fun wifiFrequency(wifi: WifiRaw): SensorReading? =
        wifi.frequency.takeIf { it > 0 }?.let { SensorReading.Whole(it.toLong()) }

    fun wifiSignal(wifi: WifiRaw): SensorReading? =
        wifi.rssi.takeIf { it in NO_RSSI + 1..-1 }?.let { SensorReading.Whole(it.toLong()) }

    private fun usable(address: InetAddress) = !address.isLoopbackAddress && !address.isLinkLocalAddress &&
        !address.isAnyLocalAddress && !address.isMulticastAddress

    fun ipv4(addresses: List<HostAddress>): SensorReading? =
        SensorReading.Words.of(addresses.firstOrNull { it.address is Inet4Address && usable(it.address) }
            ?.address?.hostAddress)

    /**
     * An address which lasts: never a deprecated one, a temporary one only when there is no other, as it changes every
     * day. Then a public one before one which only counts in the own network (fc00::/7), and the lowest of those, so
     * that the order in which Android lists them does not matter.
     */
    fun ipv6(addresses: List<HostAddress>): SensorReading? {
        val chosen = addresses
            .filter { it.address is Inet6Address && usable(it.address) && it.flags and DEPRECATED == 0 }
            .minWithOrNull(
                compareBy<HostAddress> { it.flags and TEMPORARY }
                    .thenBy { it.address.address[0].toInt() and 0xFE == 0xFC }
                    .thenBy { it.address.hostAddress },
            )
        return SensorReading.Words.of(chosen?.address?.hostAddress?.substringBefore('%'))
    }

    /** The first radio with a real value; an unknown one is reported as Int.MAX_VALUE. */
    fun mobileSignal(signals: List<Int>): SensorReading? =
        signals.firstOrNull { it in -160..-1 }?.let { SensorReading.Whole(it.toLong()) }

    /** Projected to the car's screen, or running on the car itself. */
    fun car(type: Int): SensorReading = SensorReading.Flag(type != 0)

    fun light(lux: Float): SensorReading? =
        lux.takeIf { it.isFinite() && it >= 0 }?.let { SensorReading.Whole(it.toDouble().roundToLong()) }

    fun pressure(hectopascal: Float): SensorReading? =
        hectopascal.takeIf { it.isFinite() && it > 0 }?.let { SensorReading.Decimal(it.toDouble()) }

    fun proximity(centimetres: Float): SensorReading? =
        centimetres.takeIf { it.isFinite() && it >= 0 }?.let { SensorReading.Whole(it.toDouble().roundToLong()) }

    fun fold(angle: Float): SensorReading? {
        if (!angle.isFinite() || angle < 0 || angle > 360) return null
        return SensorReading.Text(
            when {
                angle < 30 -> SensorText.CLOSED
                angle < 150 -> SensorText.HALF_OPEN
                else -> SensorText.OPEN
            },
        )
    }
}
