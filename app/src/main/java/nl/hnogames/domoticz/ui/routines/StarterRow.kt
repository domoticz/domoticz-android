package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.SwitchExecutor
import nl.hnogames.domoticz.routines.TargetServer
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch

/** How the server of an entry relates to the configured servers. */
sealed class StarterServerState {
    /** The entry's server is the active one. */
    object Active : StarterServerState()

    /** The entry's server is configured but is not the active one. */
    data class Other(val name: String) : StarterServerState()

    /** The entry's server is no longer configured (or an unscoped entry has no active server): kept, not fired. */
    object Missing : StarterServerState()

    /** Saved before scoping: runs on whichever server is active. */
    object UnscopedFollowsActive : StarterServerState()
}

object StarterRow {
    fun serverStateOf(servers: List<ServerInfo>?, serverId: String?, serverName: String?, active: ServerInfo?): StarterServerState =
        when (val r = SwitchExecutor.resolveServer(servers, serverId, serverName, active)) {
            TargetServer.Missing -> StarterServerState.Missing
            is TargetServer.Found -> when {
                r.followsActive -> StarterServerState.UnscopedFollowsActive
                active != null && ServerMatch.indexOf(listOf(r.server), active.serverUniqueId, active.serverName) >= 0 -> StarterServerState.Active
                else -> StarterServerState.Other(r.server.serverName.orEmpty())
            }
        }
}
