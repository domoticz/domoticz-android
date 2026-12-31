package nl.hnogames.domoticz.security

/**
 * When the app is locked. Held in memory only, so a new process starts locked.
 *
 * [now] is a monotonic clock in milliseconds that keeps counting in deep sleep, [enabled] the startup security setting.
 * Activities that are exempt from the lock are not counted. Whether an allowance has run out is decided when it is read.
 */
class AppLockState(private val now: () -> Long, private val enabled: () -> Boolean) {

    private var open = false
    private var visible = 0
    private var leftAt: Long? = null
    private var allowance = 0L
    private var trip = false
    private var screenOffAt: Long? = null

    fun isLocked(): Boolean {
        if (!enabled()) {
            // Whoever uses the app while the lock is off is not asked at once when it is switched on
            open = true
            leftAt = null
            screenOffAt = null
            return false
        }
        val time = now()
        if (screenOffAt?.let { time - it >= SCREEN_OFF_MS } == true) open = false
        if (leftAt?.let { time - it >= allowance } == true) open = false
        return !open
    }

    fun started(exempt: Boolean) {
        if (exempt) return
        isLocked()
        leftAt = null
        visible++
    }

    fun stopped(exempt: Boolean) {
        if (exempt || visible == 0) return
        if (--visible > 0) return
        leftAt = now()
        allowance = if (trip) TRIP_MS else AWAY_MS
        trip = false
    }

    /** An activity of the app is in front again: a trip that was announced is over. An [exempt] one ends none. */
    fun resumed(exempt: Boolean) {
        if (exempt) return
        isLocked()
        trip = false
        screenOffAt = null
    }

    fun screenOff() {
        if (enabled()) screenOffAt = now()
    }

    /** The app itself starts another app for a result, such as a file picker. */
    fun tripStarted() {
        trip = true
    }

    /** The answer of a trip is in. One which left the app has its allowance by now; else none was needed. */
    fun tripAnswered() {
        trip = false
    }

    fun unlocked() {
        open = true
        screenOffAt = null
        leftAt = if (visible == 0) now() else null
        allowance = AWAY_MS
    }

    companion object {
        /** How long the app may be out of sight before it locks. */
        const val AWAY_MS = 10_000L

        /** How long after the screen went off it locks. */
        const val SCREEN_OFF_MS = 0L

        /** How long the app may be out of sight during a trip it started itself. */
        const val TRIP_MS = 120_000L

        /**
         * Whether starting an activity leaves the app for a while: for a result, or for a settings screen, which is
         * also started without one. [targetPackage] is null for an implicit intent.
         */
        @JvmStatic
        fun isTrip(requestCode: Int, targetPackage: String?, ownPackage: String, action: String?): Boolean =
            targetPackage != ownPackage && (requestCode >= 0 || action != null && isSettings(action))

        private fun isSettings(action: String) = action.startsWith("android.settings.") ||
            // Health Connect, part of the system from Android 14 and an app before it
            action.startsWith("android.health.connect.action.") ||
            action == "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"
    }
}
