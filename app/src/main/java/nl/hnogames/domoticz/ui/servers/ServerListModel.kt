package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineList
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
    /** A password has to be entered. */
    val needsPassword: Boolean = false,
    /** It was saved and cannot be read: it is entered again. */
    val unreadable: Boolean = false,
) {
    override fun toString() = "ServerRow(active=$active, enabled=$enabled)"
}

/** The server which takes over when the active one is deleted; [switchedOn]: it was off. */
data class Successor(val name: String, val switchedOn: Boolean) {
    override fun toString() = "Successor(switchedOn=$switchedOn)"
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
            address = address(it, servers),
            active = active != null && same(it, active.serverUniqueId, active.serverName),
            enabled = it.isEnabled,
            needsPassword = needsPassword(it),
            unreadable = it.hasUnreadableLogin(),
        )
    }

    /**
     * A saved password cannot be read, or an address in use has a user name without a password. Only the sides the
     * editor shows: the one used at home is there only when it differs.
     */
    fun needsPassword(server: ServerInfo): Boolean {
        fun lacks(username: String?, password: String?) = !username.isNullOrEmpty() && password.isNullOrEmpty()
        val differs = server.isLocalServerAddressDifferent
        return server.hasUnreadableLogin() ||
            !(server.useOnlyLocal && differs) && lacks(server.remoteServerUsername, server.remoteServerPassword) ||
            differs && lacks(server.localServerUsername, server.localServerPassword)
    }

    /** The host; port and folder too when another server has the same one. */
    private fun address(server: ServerInfo, all: List<ServerInfo>): String {
        fun host(s: ServerInfo) = s.remoteServerUrl.orEmpty().substringAfterLast('@')
        val host = host(server)
        if (host.isEmpty() || all.count { host(it).equals(host, ignoreCase = true) } < 2) return host
        val port = server.remoteServerPort.orEmpty().let { if (it.isEmpty()) "" else ":$it" }
        val folder = server.remoteServerDirectory.orEmpty().trim('/').let { if (it.isEmpty()) "" else "/$it" }
        return host + port + folder
    }

    /**
     * The server the settings open for the server in use, or null to add one: any stored server is edited, also one
     * without a name (the old settings never had one) or without an address yet.
     */
    @JvmStatic
    fun editTarget(servers: List<ServerInfo>, active: ServerInfo?): ServerInfo? = active?.takeIf { a ->
        !a.serverName.isNullOrEmpty() || !a.remoteServerUrl.isNullOrEmpty() || !a.localServerUrl.isNullOrEmpty() ||
            servers.any { same(it, a.serverUniqueId, a.serverName) }
    }

    /**
     * Whether a server added now becomes the active one: there is none to use, or it is the blank placeholder of a fresh
     * or skipped setup, which has no name and no address.
     */
    fun addedTakesOver(servers: List<ServerInfo>, active: ServerInfo?): Boolean {
        val current = editTarget(servers, active) ?: return true
        return current.serverName.isNullOrEmpty() && current.remoteServerUrl.isNullOrEmpty() &&
            current.localServerUrl.isNullOrEmpty()
    }

    /** The one in use stays on. */
    fun switchEnabled(row: ServerRow, problem: ListProblem): Boolean =
        problem != ListProblem.DAMAGED && !(row.active && row.enabled)

    fun offersMakeActive(row: ServerRow): Boolean = !row.active && row.enabled

    fun offersAdd(problem: ListProblem): Boolean = problem != ListProblem.DAMAGED

    /**
     * The server ids and names of the routines that name a server; null when the routines, or one of them, cannot be
     * read.
     */
    fun routinePins(list: RoutineList): List<Pair<String?, String?>>? = when (list) {
        RoutineList.Missing -> emptyList()
        is RoutineList.Unreadable -> null
        is RoutineList.Ok -> list.entries.map { (it as? RoutineEntry.Ready)?.routine ?: return null }
            .filterNot { it.activeServer }.map { it.serverId to it.serverName }
    }

    fun problem(damaged: Boolean, unreadable: Boolean): ListProblem = when {
        damaged -> ListProblem.DAMAGED
        unreadable -> ListProblem.INCOMPLETE
        else -> ListProblem.NONE
    }

    /** Who becomes active when this server is deleted; null when this one is not active. */
    fun successor(servers: List<ServerInfo>, active: ServerInfo?, id: String, name: String): Successor? {
        val index = servers.indexOfFirst { same(it, id, name) }
        if (index < 0 || servers.size < 2 || active == null || !same(active, id, name)) return null
        val remaining = servers.filterIndexed { i, _ -> i != index }
        val next = remaining[ServerUtil.successorIndex(remaining, index)]
        return Successor(next.serverName.orEmpty(), !next.isEnabled)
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
