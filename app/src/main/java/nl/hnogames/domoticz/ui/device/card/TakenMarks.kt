package nl.hnogames.domoticz.ui.device.card

import android.os.SystemClock
import nl.hnogames.domoticz.ui.device.DeviceKey

/**
 * The momentary commands (a scene, a push button, a blind stop) which the server has just taken: their card or button
 * shows a check mark for a moment. Kept by device, not by view, so a list which is bound or built again neither loses
 * the mark nor moves it to another card. Main thread only.
 */
class TakenMarks(private val clock: () -> Long) {
    private val until = HashMap<DeviceKey, Long>()
    private val watchers = ArrayList<() -> Unit>()

    fun mark(key: DeviceKey) {
        until[key] = clock() + SHOWN_MS
        watchers.toList().forEach { it() }
    }

    /** How long the mark of [key] still shows, 0 when it does not. */
    fun remaining(key: DeviceKey?): Long {
        val end = until[key] ?: return 0
        val left = end - clock()
        if (left > 0) return left
        until.remove(key)
        return 0
    }

    fun watch(watcher: () -> Unit) {
        if (watcher !in watchers) watchers.add(watcher)
    }

    fun unwatch(watcher: () -> Unit) {
        watchers.remove(watcher)
    }

    companion object {
        const val SHOWN_MS = 1000L

        val app = TakenMarks { SystemClock.uptimeMillis() }

        @JvmStatic
        fun taken(key: DeviceKey) = app.mark(key)
    }
}
