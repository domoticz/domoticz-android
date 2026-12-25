package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** One server as the list shows it. */
data class ServerRow(
    val id: String,
    val name: String,
    val address: String,
    val active: Boolean,
    val enabled: Boolean,
) {
    override fun toString() = "ServerRow(active=$active, enabled=$enabled)"
}

/** What the stored list could not give. */
enum class ListProblem {
    NONE,

    /** Some servers could not be read; they are kept as stored. */
    INCOMPLETE,

    /** Nothing could be read; nothing is written until the user replaces the list. */
    DAMAGED,
}

/** Pure decisions of the server list. */
object ServerListModel {
    fun rows(servers: List<ServerInfo>, active: ServerInfo?): List<ServerRow> = servers.map {
        ServerRow(
            id = it.serverUniqueId.orEmpty(),
            name = it.serverName.orEmpty(),
            address = it.remoteServerUrl.orEmpty().substringAfterLast('@'),
            active = active != null && same(it, active.serverUniqueId, active.serverName),
            enabled = it.isEnabled,
        )
    }

    fun problem(damaged: Boolean, unreadable: Boolean): ListProblem = when {
        damaged -> ListProblem.DAMAGED
        unreadable -> ListProblem.INCOMPLETE
        else -> ListProblem.NONE
    }

    /** The name of the server that becomes active when this one is deleted; null when this one is not active. */
    fun successor(servers: List<ServerInfo>, active: ServerInfo?, id: String, name: String): String? {
        val index = servers.indexOfFirst { same(it, id, name) }
        if (index < 0 || servers.size < 2 || active == null || !same(active, id, name)) return null
        val remaining = servers.filterIndexed { i, _ -> i != index }
        return remaining[ServerUtil.successorIndex(remaining, index)].serverName
    }

    /**
     * How many of [pins], the server id and name that routines or widgets store, are this server. One without
     * either follows the active server and does not count.
     */
    fun uses(servers: List<ServerInfo>, id: String, name: String, pins: List<Pair<String?, String?>>): Int {
        val index = servers.indexOfFirst { same(it, id, name) }
        if (index < 0) return 0
        return pins.count { (pinId, pinName) ->
            (!pinId.isNullOrEmpty() || !pinName.isNullOrEmpty()) && ServerMatch.indexOf(servers, pinId, pinName) == index
        }
    }

    fun same(server: ServerInfo, id: String?, name: String?): Boolean =
        server.serverUniqueId == id && server.serverName == name
}
