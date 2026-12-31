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
