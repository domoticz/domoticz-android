package nl.hnogames.domoticz.ui.device.detail

import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit

/** The user chosen period of a graph, as the text "YYYY-MM-DDTYYYY-MM-DD" (start, end; both days included) that Domoticz takes as `range`. */
object CustomRange {
    val REGEX = Regex("""\d{4}-\d{2}-\d{2}T\d{4}-\d{2}-\d{2}""")
    private const val YEAR_SPAN_DAYS = 92L

    /** The start and end day of [text]; null for text of another shape, an impossible date (2024-02-30) or a start after the end. */
    fun parse(text: String?): Pair<LocalDate, LocalDate>? {
        if (text == null || !REGEX.matches(text)) return null
        return try {
            val start = LocalDate.parse(text.substring(0, 10))
            val end = LocalDate.parse(text.substring(11))
            if (start.isAfter(end)) null else start to end
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /** The text for a period picked as UTC midnights (what MaterialDatePicker returns). */
    fun format(startUtcMs: Long, endUtcMs: Long): String =
        "${day(startUtcMs)}T${day(endUtcMs)}"

    private fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toString()

    /** Milliseconds from the start day to the end day (UTC); 0 when [text] is not valid. */
    fun spanMs(text: String?): Long {
        val (s, e) = parse(text) ?: return 0L
        return TimeUnit.DAYS.toMillis(e.toEpochDay() - s.toEpochDay())
    }

    /** How a period is read: [GraphRange.YEAR] (weekly buckets) over 92 days, else [GraphRange.MONTH]. Never DAY. */
    fun semantics(text: String?): GraphRange =
        if (spanMs(text) > TimeUnit.DAYS.toMillis(YEAR_SPAN_DAYS)) GraphRange.YEAR else GraphRange.MONTH
}
