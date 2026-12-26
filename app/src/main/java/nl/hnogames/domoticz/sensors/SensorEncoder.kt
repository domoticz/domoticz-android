package nl.hnogames.domoticz.sensors

import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The texts sent to Domoticz: fixed English, so that scripts keep working in every app language. */
enum class SensorText(val sent: String) {
    WIFI("Wi-Fi"),
    MOBILE_DATA("Mobile data"),
    ETHERNET("Ethernet"),
    OTHER("Other"),
    AC("AC"),
    USB("USB"),
    WIRELESS("Wireless"),
    DOCK("Dock"),
    NONE("None"),
    GOOD("Good"),
    OVERHEATED("Overheated"),
    DEAD("Dead"),
    OVER_VOLTAGE("Over voltage"),
    COLD("Cold"),
    FAILURE("Failure"),
    UNKNOWN("Unknown"),
    NORMAL("Normal"),
    VIBRATE("Vibrate"),
    SILENT("Silent"),
}

/** What was read from the phone. Not data classes: a value must not end up in a toString. */
sealed class SensorReading {
    class Percent(val value: Int) : SensorReading()
    class Flag(val on: Boolean) : SensorReading()
    class Decimal(val value: Double) : SensorReading()
    class Text(val value: SensorText) : SensorReading()

    /** The next alarm in the phone's own time; null when none is set. */
    class Alarm(val time: LocalDateTime?) : SensorReading()
}

/** The nvalue and svalue of an udevice. */
class SensorValue(val nvalue: Int, val svalue: String)

object SensorEncoder {
    private val ALARM = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)

    /** Null when the reading cannot be sent for this sensor: then nothing is sent, never a 0 instead. */
    fun encode(sensor: PhoneSensor, reading: SensorReading): SensorValue? = when (sensor.type) {
        SensorDeviceType.SWITCH -> (reading as? SensorReading.Flag)?.let { SensorValue(if (it.on) 1 else 0, "") }
        SensorDeviceType.PERCENTAGE ->
            (reading as? SensorReading.Percent)?.takeIf { it.value in 0..100 }?.let { SensorValue(0, it.value.toString()) }
        // always Celsius
        SensorDeviceType.TEMPERATURE -> decimal(reading)?.let { SensorValue(0, it) }
        SensorDeviceType.GIGABYTES ->
            decimal(reading)?.takeIf { BigDecimal(it).signum() >= 0 }?.let { SensorValue(0, it) }
        SensorDeviceType.TEXT -> if (sensor == PhoneSensor.NEXT_ALARM) {
            (reading as? SensorReading.Alarm)?.let { SensorValue(0, it.time?.format(ALARM) ?: SensorText.NONE.sent) }
        } else {
            (reading as? SensorReading.Text)?.let { SensorValue(0, it.value.sent) }
        }
    }

    private fun decimal(reading: SensorReading): String? {
        val value = (reading as? SensorReading.Decimal)?.value ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return String.format(Locale.ROOT, "%.1f", value)
    }
}
