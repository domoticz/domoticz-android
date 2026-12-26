package nl.hnogames.domoticz.sensors

import android.content.Context
import nl.hnogames.domoticz.ui.servers.connectsElsewhere
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** A sign-in or new server settings end the pauses of the sensors' server. Nothing of the login is read or kept. */
object SensorSignIn {
    /** Whether [serverName] is where the sensors go, so that a run is due. */
    fun reset(store: SensorStore, servers: List<ServerInfo>, serverName: String, newSettings: Boolean): Boolean {
        val state = store.state() ?: return false
        val chosen = state.server ?: return false
        val target = ServerMatch.find(servers, chosen.id, chosen.name) ?: return false
        if (target.serverName != serverName) return false
        val record = store.record(target, servers) ?: return false
        // nothing is stored for a server of which nothing is known
        if (record != ServerRecord()) {
            store.update(target, servers) { SensorActions.signInChanged(it, newSettings) }
        }
        return state.on
    }

    /** A stored server was saved as [after]; only another address or login ends pauses. */
    @JvmStatic
    fun saved(context: Context, before: ServerInfo?, after: ServerInfo) {
        if (before != null && connectsElsewhere(before, after)) changed(context, after.serverName.orEmpty(), true)
    }

    fun changed(context: Context, serverName: String, newSettings: Boolean) {
        val servers = ServerUtil(context).serverList.orEmpty()
        if (reset(SensorStore.of(context), servers, serverName, newSettings)) SensorScheduler.runNow(context)
    }
}
