package nl.hnogames.domoticz.ui.onboarding

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.servers.AndroidServerEditorEnv
import nl.hnogames.domoticz.ui.servers.ServerEditorEnv
import nl.hnogames.domoticz.ui.servers.ServerEditorState
import nl.hnogames.domoticz.ui.servers.ServerSwitcher
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** Keeps the [controller] over a rotation. */
class OnboardingViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val _changes = MutableLiveData(0)

    /** Ticks after every change of [controller]. */
    val changes: LiveData<Int> get() = _changes

    val controller = OnboardingController(
        object : ServerEditorState {
            override fun get(key: String): String? = handle[key]
            override fun set(key: String, value: String?) {
                handle[key] = value
            }
        },
        AndroidOnboardingEnv(app, AndroidServerEditorEnv(app)),
        app.getString(R.string.onboarding_server_name),
        app.getString(R.string.onboarding_demo_name),
    ) { _changes.value = (_changes.value ?: 0) + 1 }

    init {
        controller.start()
    }

    override fun onCleared() {
        controller.editor?.cancelTest()
    }
}

private class AndroidOnboardingEnv(private val app: Application, editor: ServerEditorEnv) :
    OnboardingEnv, ServerEditorEnv by editor {
    private fun util(): ServerUtil = StaticHelper.getServerUtil(app, true)

    override fun active(): ServerInfo? = util().activeServer?.let { ServerUtil.copyOf(it) }

    override fun servers(): List<ServerInfo> = util().serverList.map { ServerUtil.copyOf(it) }

    override fun activate(server: ServerInfo) = ServerSwitcher.switchTo(app, server)

    override fun enable(server: ServerInfo): Boolean =
        util().setServerEnabled(server.serverUniqueId, server.serverName, true) == ServerUtil.Result.OK

    override fun listDamaged(): Boolean = util().isServerListDamaged

    override fun setCompleted(done: Boolean) = SharedPrefUtil(app).setWelcomeWizardSuccess(done)
}
