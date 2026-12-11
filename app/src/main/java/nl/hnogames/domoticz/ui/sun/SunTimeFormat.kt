package nl.hnogames.domoticz.ui.sun

import android.content.Context
import java.util.Calendar
import java.util.Date

/** Localized time of day (12h or 24h as the device is set) from a minute of the day. */
object SunTimeFormat {
    fun localized(context: Context): (Int) -> String {
        val format = android.text.format.DateFormat.getTimeFormat(context)
        val cal = Calendar.getInstance(format.timeZone)
        return { min ->
            val m = Math.floorMod(min, SunTimes.MINUTES_PER_DAY)
            cal.clear()
            cal.set(2000, Calendar.JANUARY, 1, m / 60, m % 60, 0)
            format.format(Date(cal.timeInMillis))
        }
    }
}
