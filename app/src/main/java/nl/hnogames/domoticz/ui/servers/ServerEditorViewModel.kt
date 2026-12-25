package nl.hnogames.domoticz.ui.servers

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.widgets.WidgetUpdateHelper
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import nl.hnogames.domoticzapi.Utils.SessionUtil

/** Keeps the [editor] over a rotation; its passwords live only here. */
class ServerEditorViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val _changes = MutableLiveData(0)

    /** Ticks after every change of [editor]. */
    val changes: LiveData<Int> get() = _changes

    val editor = ServerEditorController(
        object : ServerEditorState {
            override fun get(key: String): String? = handle[key]
            override fun set(key: String, value: String?) {
                handle[key] = value
            }
        },
        AndroidServerEditorEnv(app),
    ) { _changes.value = (_changes.value ?: 0) + 1 }

    override fun onCleared() {
        editor.cancelTest()
    }
}

private class AndroidServerEditorEnv(private val app: Application) : ServerEditorEnv {
    private val tester by lazy { ConnectionTester(app) }

    /** Read anew each time: others save servers too, and a later save elsewhere must not bring back an old list. */
    private fun servers(): ServerUtil = StaticHelper.getServerUtil(app, true)

    override fun find(id: String, name: String): ServerInfo? {
        val servers = servers()
        fun matches(s: ServerInfo) = s.serverUniqueId == id && s.serverName == name
        // the one in use can be missing from the list
        val found = servers.serverList.firstOrNull(::matches) ?: servers.activeServer?.takeIf(::matches)
        return found?.let { ServerUtil.copyOf(it) }
    }

    override fun add(server: ServerInfo): ServerUtil.Result {
        val servers = servers()
        // without a server in use the added one takes that place
        val none = servers.activeServer?.serverName.isNullOrEmpty()
        val result = servers.addServer(server)
        if (result == ServerUtil.Result.OK && none) servers.setActiveServer(server)
        return result
    }

    override fun update(id: String, name: String, edited: ServerInfo): ServerUtil.Result =
        servers().updateServer(id, name, edited)

    override fun saved(before: ServerInfo?, after: ServerInfo) {
        if (before == null || !connectsElsewhere(before, after)) return
        // what was fetched is of the old address or login
        after.setConfigInfo(app, null)
        val active = StaticHelper.getServerUtil(app).activeServer
        if (active?.serverUniqueId == after.serverUniqueId) SessionUtil(app).clearSessionCookie()
        WidgetUpdateHelper.requestImmediateReload(app)
    }

    private fun connectsElsewhere(before: ServerInfo, after: ServerInfo): Boolean {
        fun connection(s: ServerInfo) = listOf(
            s.remoteServerUrl, s.remoteServerPort, s.remoteServerSecure, s.remoteServerDirectory,
            s.remoteServerUsername, s.remoteServerPassword,
            s.localServerUrl, s.localServerPort, s.localServerSecure, s.localServerDirectory,
            s.localServerUsername, s.localServerPassword,
            s.getIsLocalServerAddressDifferent(), s.useOnlyLocal,
        )
        return connection(before) != connection(after)
    }

    override fun test(
        draft: ServerDraft, stored: ServerInfo?, tested: TestedAddress, done: (ConnectionTestResult) -> Unit,
    ) = tester.test(draft, stored, tested, done)

    override fun cancelTest() = tester.cancel()
}
