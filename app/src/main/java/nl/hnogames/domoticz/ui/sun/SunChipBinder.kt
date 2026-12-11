package nl.hnogames.domoticz.ui.sun

import android.os.SystemClock
import com.google.android.material.chip.Chip
import nl.hnogames.domoticz.R
import nl.hnogames.domoticzapi.Containers.SunRiseInfo

/** Sun times and the clock they were fetched at; keeps the chip text current without refetching. */
class SunChipState(val times: SunTimes, private val serverTimeMin: Int?, private val fetchedAtElapsed: Long) {
    /** "Now" as a minute of the day: server time plus the time since the fetch (device time of day when the server time is unknown). */
    fun nowMin(): Int {
        val elapsed = SystemClock.elapsedRealtime() - fetchedAtElapsed
        if (serverTimeMin == null) {
            val c = java.util.Calendar.getInstance()
            return c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
        }
        return SunTimes.nowMinutes(serverTimeMin, elapsed)
    }

    companion object {
        @JvmStatic
        fun from(info: SunRiseInfo): SunChipState = SunChipState(
            SunTimes.parse(
                info.astrTwilightStart, info.nautTwilightStart, info.civTwilightStart,
                info.sunrise, info.sunset,
                info.civTwilightEnd, info.nautTwilightEnd, info.astrTwilightEnd,
                info.dayLength
            ),
            SunTimes.parseMinutes(info.serverTime),
            SystemClock.elapsedRealtime()
        )
    }
}

object SunChipBinder {
    /** True when the chip would have text to show for [state]. */
    @JvmStatic
    fun hasText(context: android.content.Context, state: SunChipState): Boolean =
        SunChipText.of(state.times, state.nowMin(), SunTimeFormat.localized(context)).text.isNotEmpty()

    /** Fills [chip] from [state]; hides it when there is nothing to show. */
    @JvmStatic
    fun bind(chip: Chip, state: SunChipState) {
        val ctx = chip.context
        val format = SunTimeFormat.localized(ctx)
        val label = SunChipText.of(state.times, state.nowMin(), format)
        val rise = state.times.keptSunrise()
        val set = state.times.keptSunset()
        if (label.text.isEmpty()) {
            chip.visibility = android.view.View.GONE
            return
        }
        chip.setChipIconResource(if (label.isDay) R.drawable.ic_sun_24 else R.drawable.ic_moon_24)
        chip.text = if (label.isDay) label.text else ctx.getString(R.string.sun_chip_sunrise, label.text)
        chip.contentDescription = if (rise != null && set != null) {
            ctx.getString(R.string.sun_chip_description, format(rise), format(set))
        } else chip.text
        chip.visibility = android.view.View.VISIBLE
    }
}
