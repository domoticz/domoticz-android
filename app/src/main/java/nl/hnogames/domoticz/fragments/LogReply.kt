package nl.hnogames.domoticz.fragments

import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.DomoticzValues

/** What a failed load of the log means. */
object LogReply {
    /**
     * Whether [error] only says that the filter [level] has no rows. Domoticz leaves "result" out then. Every other
     * error is told to the user, a refused sign-in too.
     */
    @JvmStatic
    fun showsEmptyList(error: Exception?, level: Int): Boolean =
        level != DomoticzValues.Log.LOGLEVEL.ALL && Domoticz.isMissingResult(error)
}
