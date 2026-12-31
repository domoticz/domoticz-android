package nl.hnogames.domoticz.utils

import android.content.Context
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Utils.UsefulBits

/**
 * The cache keys of the lists and of the server config: each user of each server has its own, so that nothing of another
 * server or user is ever shown.
 */
object ListCache {
    private val LIST = Regex("(Devices|Switches|Scenes|Plans|Plan\\d+|TemperatureDevices|WeatherDevices|UtilityDevices|ConfigInfo|VoiceCatalog)(#[0-9a-f]+)?@.*")

    /** A clock which is set right moves a little; what was saved further in the future has no known age. */
    private const val CLOCK_SLACK_MS = 60_000L

    /** Whether [key] holds a list of the server with the id [serverId]. */
    fun isOfServer(key: String, serverId: String?): Boolean =
        LIST.matches(key) && key.substringAfter('@').startsWith("${serverId.orEmpty()}:")

    /**
     * Whether nothing reads [key] any more: a room which was not kept per server, or a list of a server which is not in
     * [servers], the keys of which are [of] an empty base. With no server known, no server's list goes. A list which
     * was not kept per user is not read either, and neither is a voice catalog of before.
     */
    fun isObsolete(key: String, servers: Set<String>): Boolean = when {
        key.startsWith("VoiceCatalog:") -> true
        '@' !in key -> key.startsWith("Plan")
        !LIST.matches(key) -> false
        '#' !in key.substringBefore('@') -> true
        else -> servers.isNotEmpty() && key.substring(key.indexOf('@')) !in servers
    }

    /**
     * The keys of an empty base of [servers], for [isObsolete]. None when the list was not read [partly]: the lists of
     * the servers which could not be read would go.
     */
    fun serverKeys(servers: List<ServerInfo?>, partly: Boolean): Set<String> =
        if (partly) emptySet()
        else servers.filterNotNull().map { of("", it.serverName, it.serverUniqueId) }.toSet()

    /** The time [saved] of a cached list, 0 when the clock has moved back since and its age is unknown. */
    @JvmStatic
    fun savedAt(saved: Long, now: Long): Long = if (saved > now + CLOCK_SLACK_MS) 0 else saved

    /** The key of [base] for the server and the user in use. Take it once per load, for the read and for the save. */
    @JvmStatic
    fun key(context: Context, base: String): String {
        val server = StaticHelper.getServerUtil(context).activeServer
        val user = server?.let {
            StaticHelper.getDomoticz(context).getUserCredentials(Domoticz.Authentication.USERNAME)
        }
        return ofUser(base, user, server?.serverName, server?.serverUniqueId)
    }

    /** The user name is in the key as a hash only. */
    fun ofUser(base: String, user: String?, serverName: String?, serverId: String?): String =
        of("$base#${UsefulBits.getMd5String(user.orEmpty())}", serverName, serverId)

    fun of(base: String, serverName: String?, serverId: String?): String = "$base@${serverId.orEmpty()}:${serverName.orEmpty()}"
}
