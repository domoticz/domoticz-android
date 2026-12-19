package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch

/** How the server of an entry relates to the configured servers. */
sealed class TriggerServerState {
    /** The entry's server is the active one. */
    object Active : TriggerServerState()

    /** The entry's server is configured but is not the active one. */
    data class Other(val name: String) : TriggerServerState()

    /** The entry's server is no longer configured (or an unscoped entry has no active server): kept, not fired. */
    object Missing : TriggerServerState()

    /** Saved before scoping: runs on whichever server is active. */
    object UnscopedFollowsActive : TriggerServerState()
}

/** A draft with the state of its server, as one list row. */
data class TriggerRow(val draft: TriggerDraft, val serverState: TriggerServerState) {
    val serverMissing: Boolean get() = serverState == TriggerServerState.Missing

    /** Enabling needs a linked device and a server that still exists. */
    val canEnable: Boolean get() = draft.deviceIdx > 0 && !serverMissing

    companion object {
        fun serverStateOf(servers: List<ServerInfo>?, serverId: String?, serverName: String?, active: ServerInfo?): TriggerServerState =
            when (val r = TriggerExecutor.resolveServer(servers, serverId, serverName, active)) {
                TriggerServer.Missing -> TriggerServerState.Missing
                is TriggerServer.Found -> when {
                    r.followsActive -> TriggerServerState.UnscopedFollowsActive
                    active != null && ServerMatch.indexOf(listOf(r.server), active.serverUniqueId, active.serverName) >= 0 -> TriggerServerState.Active
                    else -> TriggerServerState.Other(r.server.serverName.orEmpty())
                }
            }

        fun of(draft: TriggerDraft, servers: List<ServerInfo>?, active: ServerInfo?): TriggerRow =
            TriggerRow(draft, serverStateOf(servers, draft.serverId, draft.serverName, active))
    }
}
