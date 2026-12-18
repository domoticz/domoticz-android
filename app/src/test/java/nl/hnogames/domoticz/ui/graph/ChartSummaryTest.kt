package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.graph.GraphFixtures.utc
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class ChartSummaryTest {
    private val english = object : SummaryTexts {
        override fun seriesName(id: String) = when (id) {
            "temp" -> "Temperature"; "humidity" -> "Humidity"; "rain" -> "Rain"; else -> id
        }
        override fun rangeName(range: GraphRange) = range.param
        override fun header(name: String, range: String) = "$name, $range"
        override fun sentence(header: String, body: String) = "$header: $body"
        override fun minimum(value: String, time: String) = "minimum $value at $time"
        override fun maximum(value: String, time: String) = "maximum $value at $time"
        override fun average(value: String) = "average $value"
        override fun latest(value: String) = "latest $value"
        override fun total(value: String) = "total $value"
        override fun noData(header: String) = "$header: no data"
        override fun joinParts(parts: List<String>) = parts.joinToString(", ")
        override fun joinSentences(parts: List<String>) = parts.joinToString(". ")
        override fun compareHeader(metric: String, range: String, devices: Int) = "$metric, $range, comparing $devices devices"
        override fun compareDevice(name: String, minimum: String, maximum: String, latest: String) =
            "$name: minimum $minimum, maximum $maximum, latest $latest"
    }

    private val formats = TimeFormatters()
    private val format = object : SummaryFormat {
        override fun value(v: Double, unit: String) = String.format(Locale.ROOT, "%.1f", v) + if (unit.isEmpty()) "" else " $unit"
        override fun time(t: Long, range: GraphRange) =
            formats.format(t, Locale.US, if (range == GraphRange.DAY) "Hm" else "dMMM")
    }

    private fun temp(vararg p: Pair<Long, Double>, unit: String = "°C", id: String = "temp", total: TotalPolicy = TotalPolicy.NONE) =
        ChartSeries(id, unit, AxisHint.LEFT, SeriesStyle.AREA, p.map { it.first }.toLongArray(), p.map { it.second }.toDoubleArray(), null, null, total)

    private val day = temp(
        utc(2026, 3, 10, 4, 10) to 18.2, utc(2026, 3, 10, 10, 0) to 19.3,
        utc(2026, 3, 10, 15, 30) to 23.1, utc(2026, 3, 10, 22, 0) to 21.0
    )

    @Test
    fun theTemperatureSentence() {
        assertEquals(
            "Temperature, day: minimum 18.2 °C at 04:10, maximum 23.1 °C at 15:30, average 20.4 °C, latest 21.0 °C",
            ChartSummary.series(day, GraphRange.DAY, english, format)
        )
    }

    @Test
    fun aViewportOnlyCountsItsPoints() {
        assertEquals(
            "Temperature, day: minimum 19.3 °C at 10:00, maximum 23.1 °C at 15:30, average 21.2 °C, latest 23.1 °C",
            ChartSummary.series(day, GraphRange.DAY, english, format, utc(2026, 3, 10, 9), utc(2026, 3, 10, 16))
        )
    }

    @Test
    fun theBandCountsForMinimumAndMaximum() {
        val s = ChartSeries(
            "temp", "°C", AxisHint.LEFT, SeriesStyle.AREA, longArrayOf(utc(2026, 2, 1), utc(2026, 2, 2)),
            doubleArrayOf(10.0, 11.0), doubleArrayOf(6.0, 7.0), doubleArrayOf(15.0, 14.0)
        )
        assertEquals(
            "Temperature, month: minimum 6.0 °C at 1 Feb, maximum 15.0 °C at 1 Feb, average 10.5 °C, latest 11.0 °C",
            ChartSummary.series(s, GraphRange.MONTH, english, format)
        )
    }

    @Test
    fun aTotalComesLast() {
        val rain = temp(utc(2026, 3, 9) to 0.5, utc(2026, 3, 10) to 3.0, unit = "mm", id = "rain", total = TotalPolicy.ALWAYS)
        assertEquals(
            "Rain, week: minimum 0.5 mm at 9 Mar, maximum 3.0 mm at 10 Mar, average 1.8 mm, latest 3.0 mm, total 3.5 mm",
            ChartSummary.series(rain, GraphRange.WEEK, english, format)
        )
    }

    @Test
    fun aUnitlessSeriesHasNoTrailingSpace() {
        val s = temp(utc(2026, 3, 10, 1) to 5.0, unit = "")
        assertEquals(
            "temp, day: minimum 5.0 at 01:00, maximum 5.0 at 01:00, average 5.0, latest 5.0",
            ChartSummary.series(s, GraphRange.DAY, english, format, name = "temp")
        )
    }

    @Test
    fun noDataInTheWindow() {
        assertEquals("Temperature, day: no data", ChartSummary.series(day, GraphRange.DAY, english, format, 0L, 1L))
    }

    @Test
    fun severalSeriesGiveOneSentenceEach() {
        val hum = temp(utc(2026, 3, 10, 4, 10) to 40.0, utc(2026, 3, 10, 5, 0) to 50.0, unit = "%", id = "humidity")
        assertEquals(
            "Temperature, day: minimum 18.2 °C at 04:10, maximum 23.1 °C at 15:30, average 20.4 °C, latest 21.0 °C. " +
                "Humidity, day: minimum 40.0 % at 04:10, maximum 50.0 % at 05:00, average 45.0 %, latest 50.0 %",
            ChartSummary.all(listOf(day, hum), GraphRange.DAY, english, format)
        )
    }

    @Test
    fun theCompareText() {
        val kitchen = CompareDevice("1", "Kitchen", listOf(day))
        val hall = CompareDevice("2", "Hall", listOf(temp(utc(2026, 3, 10, 6) to 17.0, utc(2026, 3, 10, 7) to 19.0)))
        val set = CompareMath.build(listOf(kitchen, hall), CompareMetric.TEMPERATURE)!!
        assertEquals(
            "Temperature, day, comparing 2 devices: Kitchen: minimum 18.2 °C, maximum 23.1 °C, latest 21.0 °C. " +
                "Hall: minimum 17.0 °C, maximum 19.0 °C, latest 19.0 °C",
            ChartSummary.compare(set, GraphRange.DAY, english, format)
        )
        // a device without points in the window is left out and not counted
        assertEquals(
            "Temperature, day, comparing 1 devices: Hall: minimum 17.0 °C, maximum 19.0 °C, latest 19.0 °C",
            ChartSummary.compare(set, GraphRange.DAY, english, format, utc(2026, 3, 10, 6), utc(2026, 3, 10, 8))
        )
        assertEquals("Temperature, day, comparing 0 devices: no data", ChartSummary.compare(set, GraphRange.DAY, english, format, 0L, 1L))
    }
}
