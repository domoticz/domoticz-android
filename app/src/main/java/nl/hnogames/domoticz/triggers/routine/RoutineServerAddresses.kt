package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** Why an import removed codes of this device or switched routines off. */
enum class LostCodes {
    /** The server of a code has another address after the import. */
    ADDRESS_CHANGED,

    /** The stored server list cannot be read, so the addresses cannot be compared. */
    SERVERS_UNREADABLE,

    /** The file brings another device or server for the action of a code. */
    NOT_FITTING,

    /** The codes are of a newer version and the server settings change, so they cannot be checked. */
    NEWER_CODES,

    /** A routine for a lock or protected device was switched off, as its server has another address. */
    GUARDED_MOVED,

    /** Servers moved, but the routines are of a newer version and could not be switched off. */
    ROUTINES_NOT_CHANGED,
}

/** Told when an import removed codes or switched off guarded routines; once per reason. */
fun interface CodeLoss {
    fun lost(why: LostCodes)
}

/**
 * Where the stored server settings send a routine, to compare before and after an import. Pure; it reads the values of
 * the "remote_servers" and "active_server" keys with ServerUtil and finds the server as a send does. It holds addresses,
 * so none of it is ever logged.
 */
internal class RoutineServerAddresses private constructor(
    private val list: String?, private val active: String?, private val stored: ServerUtil.StoredServers,
) {
    /**
     * True when a send for [id] / [name] (with neither: the active server) goes to the same address with [after] as
     * with this. Settings that are unchanged cannot move; otherwise anything that could mean two servers counts as moved.
     */
    fun same(id: String?, name: String?, after: RoutineServerAddresses): Boolean {
        val unchanged = list == after.list && active == after.active
        val before = address(id, name, unchanged) ?: return false
        return unchanged || before == after.address(id, name, false)
    }

    /** True when [code] goes to the same address with [after] as with this. */
    fun sameFor(code: RoutineCode, after: RoutineServerAddresses): Boolean = same(code.serverId, code.serverName, after)

    private fun address(id: String?, name: String?, unchanged: Boolean): List<Any>? {
        var serverId = id
        var serverName = name
        if (id.isNullOrEmpty() && name.isNullOrEmpty()) {
            serverId = stored.active.serverUniqueId
            serverName = stored.active.serverName
        }
        if (!unchanged && stored.isAmbiguous(serverId, serverName)) return null
        val found = ServerMatch.find(stored.servers, serverId, serverName) ?: return null
        val address = fields(found)
        // a save writes the active server over the entry with its id and name (ServerUtil.save), so the next one can
        // move that entry
        val active = stored.active
        val overwritten = found.serverUniqueId == active.serverUniqueId && found.serverName == active.serverName
        return address.takeUnless { !unchanged && overwritten && fields(active) != address }
    }

    private fun fields(server: ServerInfo): List<Any> {
        val onlyLocal = server.useOnlyLocal
        val different = server.isLocalServerAddressDifferent
        val address = ArrayList<Any>()
        if (!onlyLocal) {
            address.addAll(listOf(
                server.remoteServerUrl.orEmpty(), server.remoteServerPort.orEmpty(),
                server.remoteServerDirectory.orEmpty(), server.remoteServerSecure,
            ))
        }
        if (onlyLocal || different) {
            address.addAll(listOf(
                "local", server.localServerUrl.orEmpty(), server.localServerPort.orEmpty(),
                server.localServerDirectory.orEmpty(), server.localServerSecure,
            ))
        }
        // the networks on which the local address is used decide who can answer at it
        if (!onlyLocal && different) address.addAll(server.localServerSsid.orEmpty().sorted())
        return address
    }

    override fun toString() = "RoutineServerAddresses"

    companion object {
        /** Null when [list] holds no server that can be read. */
        fun read(list: String?, active: String?): RoutineServerAddresses? =
            ServerUtil.readStored(list, active)?.let { RoutineServerAddresses(list, active, it) }
    }
}
