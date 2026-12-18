package nl.hnogames.domoticz.widgets

import android.content.Context
import com.google.gson.GsonBuilder
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil

/**
 * One pinned [Domoticz] per server for the whole process. Widgets never use the app's Domoticz singleton or its
 * active server: a refresh must not switch the app to another server, and it keeps its own session cookie
 * (scope: [WidgetServers.sessionScope]).
 */
object WidgetDomoticz {
    private class Entry(val signature: String, val domoticz: Domoticz)

    private val gson = GsonBuilder().excludeFieldsWithoutExposeAnnotation().create()
    private val instances = HashMap<String, Entry>()

    /** The server list as persisted right now, with the app's active server; read once per refresh batch. */
    class Snapshot internal constructor(private val servers: List<ServerInfo>?, private val active: ServerInfo?) {
        fun resolve(serverId: String?, serverName: String?): ServerResolution =
            WidgetServers.resolve(servers, serverId, serverName, active)

        /** Whether [server] is the app's active server (by id, then name). */
        fun isActive(server: ServerInfo?): Boolean =
            server != null && active != null && ServerMatch.indexOf(listOf(active), server.serverUniqueId, server.serverName) >= 0
    }

    @JvmStatic
    fun snapshot(context: Context): Snapshot {
        val util = ServerUtil(context.applicationContext)
        return Snapshot(util.serverList, util.activeServer)
    }

    /**
     * The pinned instance for [server]; rebuilt when the server's settings changed since it was made, so edited
     * credentials or URLs apply. Create it on the main thread (Domoticz registers connectivity listeners).
     */
    @JvmStatic
    @Synchronized
    fun forServer(context: Context, server: ServerInfo): Domoticz {
        server.serverUniqueId // generates the in-memory id now, so the signature below is the same on every call
        val scope = WidgetServers.sessionScope(server.serverName)
        val signature = gson.toJson(server)
        val cached = instances[scope]
        if (cached != null && cached.signature == signature) return cached.domoticz
        val created = Domoticz(
            context.applicationContext,
            AppController.getInstance().requestQueue,
            server,
            scope
        )
        instances[scope] = Entry(signature, created)
        return created
    }
}
