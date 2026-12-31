package nl.hnogames.domoticz.utils

import android.content.Context
import nl.hnogames.domoticz.helpers.StaticHelper

/** The cache keys of the lists: each server has its own, so that no list of another server is ever shown. */
object ListCache {
    private val LIST = Regex("(Devices|Switches|Scenes|Plans|Plan\\d+|TemperatureDevices|WeatherDevices|UtilityDevices)@.*")

    /** A clock which is set right moves a little; what was saved further in the future has no known age. */
    private const val CLOCK_SLACK_MS = 60_000L

    /** Whether [key] holds a list of the server with the id [serverId]. */
    fun isOfServer(key: String, serverId: String?): Boolean =
        LIST.matches(key) && key.substringAfter('@').startsWith("${serverId.orEmpty()}:")

    /**
     * Whether nothing reads [key] any more: a room which was not kept per server, or a list of a server which is not in
     * [servers], the keys of which are [of] an empty base. With no server known, no server's list goes.
     */
    fun isObsolete(key: String, servers: Set<String>): Boolean =
        if ('@' !in key) key.startsWith("Plan")
        else servers.isNotEmpty() && LIST.matches(key) && key.substring(key.indexOf('@')) !in servers

    /** The time [saved] of a cached list, 0 when the clock has moved back since and its age is unknown. */
    @JvmStatic
    fun savedAt(saved: Long, now: Long): Long = if (saved > now + CLOCK_SLACK_MS) 0 else saved

    /** The key of [base] for the server in use. Take it once per load, for the read and for the save. */
    @JvmStatic
    fun key(context: Context, base: String): String {
        val server = StaticHelper.getServerUtil(context).activeServer
        return of(base, server?.serverName, server?.serverUniqueId)
    }

    fun of(base: String, serverName: String?, serverId: String?): String = "$base@${serverId.orEmpty()}:${serverName.orEmpty()}"
}
