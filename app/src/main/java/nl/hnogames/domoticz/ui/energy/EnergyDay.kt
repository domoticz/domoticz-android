package nl.hnogames.domoticz.ui.energy

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * A day of the energy balance as "yyyy-MM-dd". [serverToday] is the server's Day, not the phone's date.
 * A missing [oldestDay] does not limit going back.
 */
data class EnergyDay(val day: String, val oldestDay: String?, val serverToday: String) {
    val isToday: Boolean get() = day == serverToday
    val canPrev: Boolean get() = oldestDay == null || day > oldestDay
    val canNext: Boolean get() = day < serverToday

    /** The day before, or null at the oldest day. */
    fun prev(): EnergyDay? = if (canPrev) shift(-1)?.let { copy(day = it) } else null

    /** The day after, or null on today. */
    fun next(): EnergyDay? = if (canNext) shift(1)?.let { copy(day = it) } else null

    /** The day as epoch millis of its midnight, read as UTC (as the chart times are), or null when [day] is not valid. */
    fun utcMillis(): Long? = calendar(day)?.timeInMillis

    private fun shift(delta: Int): String? {
        val c = calendar(day) ?: return null
        c.add(Calendar.DAY_OF_MONTH, delta)
        return format(c)
    }

    companion object {
        private val SHAPE = Regex("\\d{4}-\\d{2}-\\d{2}")

        private fun calendar(d: String): Calendar? {
            if (!SHAPE.matches(d)) return null
            val f = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            val date = try { f.parse(d) } catch (e: java.text.ParseException) { null } ?: return null
            return Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply { time = date }
        }

        private fun format(c: Calendar): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(c.time)

        /** Null when [day] or [serverToday] is not a valid yyyy-MM-dd; an invalid [oldestDay] counts as none. */
        @JvmStatic
        fun of(day: String?, oldestDay: String?, serverToday: String?): EnergyDay? {
            if (day == null || serverToday == null || calendar(day) == null || calendar(serverToday) == null) return null
            return EnergyDay(day, oldestDay?.takeIf { calendar(it) != null }, serverToday)
        }
    }
}
