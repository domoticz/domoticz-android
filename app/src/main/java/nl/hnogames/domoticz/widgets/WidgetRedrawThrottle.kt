package nl.hnogames.domoticz.widgets

import android.os.SystemClock

/**
 * The app redraws the widgets from the cache on every resume and again once the config is loaded (twice on a cold
 * start). A non-forced redraw within [WINDOW_MS] of the last one is skipped; forced ones always run.
 */
object WidgetRedrawThrottle {
    const val WINDOW_MS = 3_000L

    @Volatile
    private var lastAt = Long.MIN_VALUE

    /** Pure: may a redraw at [now] run, given the last one at [last] ([Long.MIN_VALUE]: never)? */
    @JvmStatic
    fun allows(last: Long, now: Long): Boolean = last == Long.MIN_VALUE || now - last >= WINDOW_MS || now < last

    /** True when the caller should redraw now (and records it). */
    @JvmStatic
    @Synchronized
    fun tryAcquire(force: Boolean): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (!force && !allows(lastAt, now)) return false
        lastAt = now
        return true
    }
}
