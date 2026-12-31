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
    STILL("Still"),
    WALKING("Walking"),
    RUNNING("Running"),
    ON_FOOT("On foot"),
    CYCLING("Cycling"),
    IN_VEHICLE("In vehicle"),
    CHARGING("Charging"),
    DISCHARGING("Discharging"),
    NOT_CHARGING("Not charging"),
    FULL("Full"),
    UNRESTRICTED("Unrestricted"),
    ACTIVE("Active"),
    WORKING_SET("Working set"),
    FREQUENT("Frequent"),
    RARE("Rare"),
    RESTRICTED("Restricted"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape"),
    RINGING("Ringing"),
    IN_CALL("In call"),
    IN_COMMUNICATION("In communication"),
    CALL_SCREENING("Call screening"),
    CLOSED("Closed"),
    HALF_OPEN("Half open"),
    OPEN("Open"),
    MOBILE_5G("5G"),
    MOBILE_4G("4G"),
    MOBILE_3G("3G"),
    MOBILE_2G("2G"),
    IDLE("Idle"),
    OFF("Off"),
    PRIORITY_ONLY("Priority only"),
    ALARMS_ONLY("Alarms only"),
    TOTAL_SILENCE("Total silence"),
}

/** What was read from the phone. Not data classes: a value must not end up in a toString. */
sealed class SensorReading {
    class Percent(val value: Int) : SensorReading()
    /** [unsure]: only counts when nothing was told before. */
    class Flag(val on: Boolean, val unsure: Boolean = false) : SensorReading()
    class Decimal(val value: Double) : SensorReading()
    class Text(val value: SensorText) : SensorReading()

    /** A position as text, and how exact it is in metres. No toString, as it says where the phone is. */
    class Place(
        val text: String,
        val accuracy: Float,
        /** Where an address was looked up. */
        val addressAt: String? = null,
    ) : SensorReading()

    /** A time as text. [instant] is set when the text depends on the zone of the phone. No toString. */
    class Moment(val text: String, val instant: String?) : SensorReading()

    /** A number without decimals. */
    class Whole(
        val value: Long,
        /** When it was measured, for the numbers which have to be of one measurement. */
        val measuredAt: String? = null,
    ) : SensorReading()

    /**
     * A text as the phone gives it: without control characters, trimmed and cut at [MAX] characters. It can name
     * things, so it has no toString of its own.
     */
    class Words private constructor(val text: String) : SensorReading() {
        companion object {
            const val MAX = 100

            /** Null when nothing is left. */
            fun of(text: String?): Words? {
                val kept = text.orEmpty().filterNot { it.isISOControl() }.trim()
                val count = kept.codePointCount(0, kept.length)
                val cut = if (count <= MAX) kept else kept.substring(0, kept.offsetByCodePoints(0, MAX)).trim()
                return if (cut.isEmpty()) null else Words(cut)
            }
        }
    }

    /** The next alarm in the phone's own time; null when none is set. */
    class Alarm(val time: LocalDateTime?) : SensorReading()
}

/** The nvalue and svalue of an udevice. */
class SensorValue(
    val nvalue: Int, val svalue: String,
    /** Of a position, in metres. Not stored. */
    val accuracy: Float = 0f,
    /** Gives way to what was sent before. Not stored. */
    val unsure: Boolean = false,
    /**
     * Where this address was looked up, which moment a time tells, or when a number of a pair was measured; kept with
     * what was sent.
     */
    val addressAt: String? = null,
) {
    /** What a threshold looks at; an svalue can hold more than the number, as "1013.2;1" does. */
    val number: BigDecimal? get() = numberOf(svalue)

    companion object {
        fun numberOf(svalue: String): BigDecimal? = svalue.substringBefore(';').toBigDecimalOrNull()
    }
}

object SensorEncoder {
    private val MAY_BE_NEGATIVE = setOf(
        PhoneSensor.BATTERY_POWER, PhoneSensor.WIFI_SIGNAL, PhoneSensor.MOBILE_SIGNAL, PhoneSensor.CHARGE_TIME_LEFT,
    )

    /** How a time is sent. */
    val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)

    /** Null when the reading cannot be sent for this sensor: then nothing is sent, never a 0 instead. */
    fun encode(sensor: PhoneSensor, reading: SensorReading): SensorValue? = when (sensor.type.shape) {
        DeviceShape.SWITCH -> (reading as? SensorReading.Flag)?.let {
            SensorValue(if (it.on) 1 else 0, "", unsure = it.unsure)
        }
        DeviceShape.PERCENT -> percentage(reading)?.let { SensorValue(0, it) }
        // always Celsius
        DeviceShape.TEMPERATURE -> decimal(reading)?.let { SensorValue(0, it) }
        DeviceShape.CUSTOM -> (whole(reading) ?: decimal(reading))
            // the battery gives power or takes it, a signal in dBm is below zero, and -1 is a charge time not known
            ?.takeIf { BigDecimal(it).signum() >= 0 || sensor in MAY_BE_NEGATIVE }
            ?.let { SensorValue(0, it, addressAt = (reading as? SensorReading.Whole)?.measuredAt) }
        DeviceShape.LUX -> whole(reading)?.takeIf { !it.startsWith("-") }?.let { SensorValue(0, it) }
        // the forecast which Domoticz wants behind the pressure is not told
        DeviceShape.BAROMETER -> decimal(reading)?.takeIf { BigDecimal(it).signum() > 0 }?.let { SensorValue(0, "$it;1") }
        DeviceShape.TEXT -> if (sensor == PhoneSensor.NEXT_ALARM) {
            (reading as? SensorReading.Alarm)?.let { SensorValue(0, it.time?.format(TIME) ?: SensorText.NONE.sent) }
        } else {
            when (reading) {
                is SensorReading.Text -> SensorValue(0, reading.value.sent)
                is SensorReading.Words -> SensorValue(0, reading.text)
                is SensorReading.Moment -> SensorValue(0, reading.text, addressAt = reading.instant)
                is SensorReading.Place -> SensorValue(0, reading.text, reading.accuracy, addressAt = reading.addressAt)
                else -> null
            }
        }
    }

    /** A whole percentage, or one with a decimal as a body is measured. */
    private fun percentage(reading: SensorReading): String? = when (reading) {
        is SensorReading.Percent -> reading.value.takeIf { it in 0..100 }?.toString()
        is SensorReading.Decimal -> decimal(reading)?.takeIf { reading.value in 0.0..100.0 }
        else -> null
    }

    private fun whole(reading: SensorReading): String? = (reading as? SensorReading.Whole)?.value?.toString()

    private fun decimal(reading: SensorReading): String? {
        val value = (reading as? SensorReading.Decimal)?.value ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        val text = String.format(Locale.ROOT, "%.1f", value)
        return if (text == "-0.0") "0.0" else text
    }
}
