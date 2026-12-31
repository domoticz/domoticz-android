package nl.hnogames.domoticz.utils

import android.content.Context
import nl.hnogames.domoticz.helpers.StaticHelper

/** The cache keys of the lists: each server has its own, so that no list of another server is ever shown. */
object ListCache {
    /** The key of [base] for the server in use. Take it once per load, for the read and for the save. */
    @JvmStatic
    fun key(context: Context, base: String): String {
        val server = StaticHelper.getServerUtil(context).activeServer
        return of(base, server?.serverName, server?.serverUniqueId)
    }

    fun of(base: String, serverName: String?, serverId: String?): String = "$base@${serverId.orEmpty()}:${serverName.orEmpty()}"
}
