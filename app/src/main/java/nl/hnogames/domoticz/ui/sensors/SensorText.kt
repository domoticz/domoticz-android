package nl.hnogames.domoticz.ui.sensors

import android.content.Context
import android.text.format.DateUtils
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.DeviceShape
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorValue

/** How the pages write a value and a time. */
object SensorText {
    /** The words for a value which stands for something else than its number, or null. */
    fun words(sensor: PhoneSensor, value: SensorValue): Int? =
        R.string.unknown.takeIf { sensor == PhoneSensor.CHARGE_TIME_LEFT && value.number?.signum() == -1 }

    fun value(context: Context, sensor: PhoneSensor, value: SensorValue): String =
        words(sensor, value)?.let(context::getString) ?: formatted(context, sensor, value)

    private fun formatted(context: Context, sensor: PhoneSensor, value: SensorValue): String = when (sensor.type.shape) {
        DeviceShape.SWITCH ->
            context.getString(if (value.nvalue == 1) R.string.sensors_value_on else R.string.sensors_value_off)
        DeviceShape.PERCENT -> context.getString(R.string.sensors_value_percent, value.svalue)
        DeviceShape.TEMPERATURE -> context.getString(R.string.sensors_value_celsius, value.svalue)
        DeviceShape.CUSTOM -> context.getString(R.string.sensors_value_unit, value.svalue, sensor.type.unit)
        DeviceShape.LUX -> context.getString(R.string.sensors_value_unit, value.svalue, "lux")
        DeviceShape.BAROMETER ->
            context.getString(R.string.sensors_value_unit, value.svalue.substringBefore(';'), "hPa")
        DeviceShape.TEXT -> value.svalue
    }

    /** A time which may be on another day. */
    fun moment(context: Context, at: Long): String = DateUtils.formatDateTime(
        context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
    )

    fun ago(at: Long): CharSequence =
        DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
}
