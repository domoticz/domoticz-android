package nl.hnogames.domoticz.ui.device.history

import java.time.Clock
import java.time.Instant
import java.time.LocalDate

sealed interface DayBucket {
    data object Today : DayBucket
    data object Yesterday : DayBucket
    data class Date(val date: LocalDate) : DayBucket
    data object Unknown : DayBucket
}

object LogGrouping {
    /** Entries by day in the zone of [clock], newest first (stable for equal times); rows without a time come last as [DayBucket.Unknown]. */
    fun group(entries: List<LogEntry>, clock: Clock): List<Pair<DayBucket, List<LogEntry>>> {
        val today = LocalDate.now(clock)
        val (known, unknown) = entries.partition { it.epochMillis != null }
        val sorted = known.sortedByDescending { it.epochMillis }
        val out = ArrayList<Pair<DayBucket, List<LogEntry>>>()
        var currentBucket: DayBucket? = null
        var current = ArrayList<LogEntry>()
        for (e in sorted) {
            val day = Instant.ofEpochMilli(e.epochMillis!!).atZone(clock.zone).toLocalDate()
            val bucket = when (day) {
                today -> DayBucket.Today
                today.minusDays(1) -> DayBucket.Yesterday
                else -> DayBucket.Date(day)
            }
            if (bucket != currentBucket) {
                if (currentBucket != null) out.add(currentBucket to current)
                currentBucket = bucket
                current = ArrayList()
            }
            current.add(e)
        }
        if (currentBucket != null) out.add(currentBucket to current)
        if (unknown.isNotEmpty()) out.add(DayBucket.Unknown to unknown)
        return out
    }

    /** The skeleton for a day header: weekday, day and month in the year of [today], else day, month and year. */
    fun skeleton(date: LocalDate, today: LocalDate): String = if (date.year == today.year) "EEEdMMM" else "dMMMyyyy"
}
