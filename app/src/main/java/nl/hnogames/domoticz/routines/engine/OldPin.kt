package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch

/**
 * What entries stored before a server got an id of its own know it by: the id it shared with another one and its name of
 * then. See [ServerMatch].
 */
data class OldPin(val sharedId: String?, val pinName: String?) {
    fun means(id: String?, name: String?): Boolean = ServerMatch.isSharedPin(sharedId, pinName, id, name)

    override fun toString() = "OldPin"

    companion object {
        /** Null when [server] never shared its id. */
        fun of(server: ServerInfo?): OldPin? = server?.sharedServerId?.let { OldPin(it, server.pinName) }
    }
}
