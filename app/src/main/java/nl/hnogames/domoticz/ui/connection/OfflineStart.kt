package nl.hnogames.domoticz.ui.connection

import nl.hnogames.domoticzapi.Utils.PlainHttpRefusedException
import nl.hnogames.domoticzapi.Utils.RequestRules

/** When a start which cannot reach Domoticz opens on the last known list. */
object OfflineStart {
    /** The cache key of the list of [page], a fragment class name; null for a page which keeps no list. */
    @JvmStatic
    fun cacheKey(page: String): String? = when (page.substringAfterLast('.')) {
        "Dashboard" -> "Devices"
        "Switches" -> "Switches"
        "Scenes" -> "Scenes"
        "Temperature" -> "TemperatureDevices"
        "Weather" -> "WeatherDevices"
        "Utilities" -> "UtilityDevices"
        "Plans" -> "Plans"
        else -> null
    }

    /**
     * Whether [error] of the start-up says no more than that Domoticz was not reached. A refusal, a certificate, an
     * address which the app will not use and a sign-in which is needed have their own screens.
     */
    @JvmStatic
    fun unreached(error: Throwable?, secondFactorNeeded: Boolean): Boolean =
        !secondFactorNeeded && RequestRules.wasAnswered(error) == false &&
            generateSequence(error) { it.cause }.none { it is PlainHttpRefusedException }
}

/**
 * The start-up of the app. It may open on the last known list, and is then run again once Domoticz answers. Kept over a
 * rotation. Main thread only.
 */
class StartUp {
    var running = false
        private set

    /** The page shows the last known list, and the start-up is not finished. */
    var offline = false
        private set

    /** Whether Domoticz answered, and when last, as the start-up saw it. */
    private var reached = false
    private var answered = 0L

    fun began() {
        running = true
    }

    /** Another start takes over. */
    fun reset() {
        offline = false
    }

    fun failed(state: ConnectionState) {
        running = false
        see(state)
    }

    fun openedOffline() {
        offline = true
        reached = false
    }

    fun errorPage() {
        offline = false
    }

    /** The start-up succeeded; true when the page shows the last known list. */
    fun finished(): Boolean {
        val was = offline
        running = false
        offline = false
        return was
    }

    /**
     * The connection is now [state]; true when the start-up has to run again: Domoticz answers again, or answered
     * since the last run failed. A run which fails while nothing else answers is not run over and over.
     */
    fun changed(state: ConnectionState, locked: Boolean): Boolean {
        if (locked) return false
        val news = state.phase == ConnectionState.Phase.OK && (!reached || (state.lastAnswer ?: 0L) > answered)
        see(state)
        return news && offline && !running
    }

    /** The app lock opened; true when the start-up has to run now, as no change may come any more. */
    fun unlocked(state: ConnectionState): Boolean = offline && !running && state.phase == ConnectionState.Phase.OK

    /** A new screen shows the page again; true when the run for the screen before it has to be done again. */
    fun restored(): Boolean {
        val interrupted = running
        running = false
        return offline && interrupted
    }

    private fun see(state: ConnectionState) {
        reached = state.phase == ConnectionState.Phase.OK
        answered = state.lastAnswer ?: 0L
    }
}
