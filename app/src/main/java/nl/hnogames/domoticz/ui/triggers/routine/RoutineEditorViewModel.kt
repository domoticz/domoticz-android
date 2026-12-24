package nl.hnogames.domoticz.ui.triggers.routine

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.triggers.routine.RoutineSideEffects
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.SceneMembersReader
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.triggers.TriggerMasterPrefs
import nl.hnogames.domoticz.ui.triggers.TriggerRepository
import nl.hnogames.domoticz.ui.triggers.TriggerRow
import nl.hnogames.domoticz.ui.triggers.TriggerTexts
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.triggers.routine.SensorValues
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import java.util.ArrayList
import nl.hnogames.domoticz.ui.triggers.TriggerKey

/** Keeps a [RoutineEditorController] over a rotation and connects it to the app. */
class RoutineEditorViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val _changes = MutableLiveData(0)

    /** Changes whenever the editor has to be drawn again. */
    val changes: LiveData<Int> get() = _changes

    val editor = RoutineEditorController(
        object : EditorState {
            override fun get(key: String): String? = handle[key]
            override fun set(key: String, value: String?) {
                handle[key] = value
            }
        },
        AndroidEditorEnv(app),
    ) { _changes.value = (_changes.value ?: 0) + 1 }

    override fun onCleared() {
        editor.clear()
    }
}

private class AndroidEditorEnv(private val app: Application) : RoutineEditorEnv {
    private val repo = TriggerRepository.create(app)
    override val store = RoutineStore.of(app)
    private val effects = RoutineSideEffects.of(app)
    override fun <T> around(change: () -> T): T = effects.around(change)
    override val mapper = DeviceUiMapper(MapperConfig(), AndroidLabelSource)

    override fun triggers(kind: TriggerKind): List<TriggerRow> = repo.rows(kind)
    override fun entry(kind: TriggerKind, key: TriggerKey): Any? = repo.entry(kind, key)
    override fun normalize(phrase: String?): String = repo.speechNormalize(phrase)

    override fun kindName(kind: TriggerKind): String = TriggerTexts.kindName(app, kind)

    override fun kindEnabled(kind: TriggerKind): Boolean = TriggerMasterPrefs.isOn(app, kind)

    override fun servers(): List<EditorServer> = repo.serverList().orEmpty().map { it.toEditor() }

    override fun activeServer(): EditorServer? = repo.activeServer()?.toEditor()

    private fun ServerInfo.toEditor() = EditorServer(serverUniqueId, serverName)

    private fun server(id: String?, name: String?): ServerInfo? =
        (TriggerExecutor.resolveServer(repo.serverList(), id, name, repo.activeServer()) as? TriggerServer.Found)?.server

    override fun hasServer(id: String?, name: String?): Boolean = server(id, name) != null

    override fun setpointBounds(serverId: String?, serverName: String?): Pair<Double, Double> {
        val sign = runCatching { server(serverId, serverName)?.getConfigInfo(app)?.tempSign }.getOrNull()
            .orEmpty().ifEmpty { "C" }
        val prefs = SharedPrefUtil(app)
        return prefs.getTemperatureSetMin(sign).toDouble() to prefs.getTemperatureSetMax(sign).toDouble()
    }

    override fun sensorUnits(serverId: String?, serverName: String?): SensorValues.Units {
        val config = runCatching { server(serverId, serverName)?.getConfigInfo(app) }.getOrNull()
        return SensorValues.Units(config?.tempSign.orEmpty().ifEmpty { "C" }, config?.windSign.orEmpty())
    }

    override fun readDevice(
        serverId: String?, serverName: String?, idx: Int, isSceneOrGroup: Boolean, done: (DeviceRead) -> Unit,
    ) {
        val server = server(serverId, serverName)
        if (server == null) {
            done(DeviceRead.NoServer)
            return
        }
        try {
            val domoticz = WidgetDomoticz.forServer(app, server)
            domoticz.getDevice(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {}

                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {
                    if (mDevicesInfo == null) done(DeviceRead.Missing)
                    else if (!isSceneOrGroup) done(DeviceRead.Found(mDevicesInfo, null))
                    else SceneMembersReader.read(domoticz, idx) { done(DeviceRead.Found(mDevicesInfo, it)) }
                }

                override fun onError(error: Exception?) =
                    // the server answered, without a result for this idx
                    done(if (error?.message?.contains(NO_RESULT) == true) DeviceRead.Missing else DeviceRead.Offline)
            }, idx, isSceneOrGroup)
        } catch (e: Exception) {
            done(DeviceRead.Offline)
        }
    }

    private companion object {
        const val NO_RESULT = "No value for result"
    }
}
