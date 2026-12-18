package nl.hnogames.domoticz.ui.graph

import android.content.Context
import androidx.core.os.ConfigurationCompat
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import java.util.Locale

/**
 * [SummaryTexts] from the string resources, so the screen reader text is translated. [names] (series id to name, for example
 * the devices of a compare view) win over the built-in series names.
 */
class AndroidSummaryTexts(private val context: Context, private val names: Map<String, String> = emptyMap()) : SummaryTexts {
    private fun s(id: Int, vararg a: Any) = context.getString(id, *a)

    override fun seriesName(id: String): String = names[id] ?: names[PaletteSlots.baseId(id)] ?: builtIn(id)

    private fun builtIn(id: String): String = when (PaletteSlots.baseId(id)) {
        SeriesMapper.TEMP -> s(R.string.chart_series_temp)
        SeriesMapper.SETPOINT -> s(R.string.chart_series_setpoint)
        SeriesMapper.HUMIDITY -> s(R.string.chart_series_humidity)
        SeriesMapper.BAROMETER -> s(R.string.chart_series_barometer)
        SeriesMapper.VALUE -> s(R.string.chart_series_value)
        SeriesMapper.VALUE2 -> s(R.string.chart_series_value2)
        SeriesMapper.USAGE -> s(R.string.chart_series_usage)
        SeriesMapper.DELIVERY -> s(R.string.chart_series_delivery)
        SeriesMapper.COUNTER -> s(R.string.chart_series_counter)
        SeriesMapper.SPEED -> s(R.string.chart_series_speed)
        SeriesMapper.DIRECTION -> s(R.string.chart_series_direction)
        SeriesMapper.UV -> s(R.string.chart_series_uv)
        SeriesMapper.U -> s(R.string.chart_series_u)
        SeriesMapper.RAIN -> s(R.string.chart_series_rain)
        SeriesMapper.CO2 -> s(R.string.chart_series_co2)
        SeriesMapper.LUX -> s(R.string.chart_series_lux)
        else -> id
    }

    override fun rangeName(range: GraphRange): String = s(
        when (range) {
            GraphRange.DAY -> R.string.graph_range_day
            GraphRange.WEEK -> R.string.graph_range_week
            GraphRange.MONTH -> R.string.graph_range_month
            GraphRange.YEAR -> R.string.graph_range_year
        }
    ).lowercase(locale(context))

    override fun header(name: String, range: String) = s(R.string.chart_summary_header, name, range)
    override fun sentence(header: String, body: String) = s(R.string.chart_summary_sentence, header, body)
    override fun minimum(value: String, time: String) = s(R.string.chart_summary_min, value, time)
    override fun maximum(value: String, time: String) = s(R.string.chart_summary_max, value, time)
    override fun average(value: String) = s(R.string.chart_summary_avg, value)
    override fun latest(value: String) = s(R.string.chart_summary_latest, value)
    override fun total(value: String) = s(R.string.chart_summary_total, value)
    override fun noData(header: String) = s(R.string.chart_summary_no_data, header)
    override fun joinParts(parts: List<String>) = parts.joinToString(s(R.string.chart_summary_part_separator))
    override fun joinSentences(parts: List<String>) = parts.joinToString(s(R.string.chart_summary_sentence_separator))
    override fun compareHeader(metric: String, range: String, devices: Int): String =
        context.resources.getQuantityString(R.plurals.chart_summary_compare_header, devices, metric, range, devices)

    override fun compareDevice(name: String, minimum: String, maximum: String, latest: String) =
        s(R.string.chart_summary_compare_device, name, minimum, maximum, latest)

    override fun span(from: String, to: String) = s(R.string.chart_summary_span, from, to)
    override fun segment(span: String, body: String) = s(R.string.chart_summary_segment, span, body)
    override fun lowHigh(low: String, high: String) = s(R.string.chart_summary_low_high, low, high)
    override fun seriesValue(name: String, value: String) = s(R.string.chart_summary_series_value, name, value)
    override fun noValues() = s(R.string.chart_summary_no_values)
}

private fun locale(context: Context): Locale = ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: Locale.getDefault()

/**
 * [SummaryFormat] for the user's locale and 12/24 hour setting. Times are formatted in UTC (server time read as UTC). The
 * formatters are cached by [TimeFormatters], keyed by the skeleton (range and 12/24 hour) and the locale, which are read on each call.
 */
class AndroidSummaryFormat(private val context: Context) : SummaryFormat {
    private val formatters = TimeFormatters { l, skeleton -> android.text.format.DateFormat.getBestDateTimePattern(l, skeleton) }

    override fun value(v: Double, unit: String): String = GraphMath.valueLabel(v.toFloat(), unit)

    override fun time(t: Long, range: GraphRange): String {
        val skeleton = GraphMath.timeSkeleton(range, android.text.format.DateFormat.is24HourFormat(context))
        return formatters.format(t, locale(context), skeleton)
    }
}
