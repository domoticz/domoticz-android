package nl.hnogames.domoticz.ui.routines.editor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.routines.engine.OldPin
import nl.hnogames.domoticz.routines.engine.RoutineSideEffects
import nl.hnogames.domoticz.routines.SwitchExecutor
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.TargetServer
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs
import nl.hnogames.domoticz.ui.routines.StarterRepository
import nl.hnogames.domoticz.ui.routines.StarterTexts
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.routines.engine.SensorValues
import nl.hnogames.domoticzapi.Containers.ServerInfo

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

    /**
     * The master switches which saving turned on, and those which stayed off: told in one message when the screen
     * closes, also after a rotation in between.
     */
    val mastersOn = LinkedHashSet<StarterKind>()
    val mastersOff = LinkedHashSet<StarterKind>()

    override fun onCleared() {
        editor.clear()
    }
}

private class AndroidEditorEnv(private val app: Application) : RoutineEditorEnv {
    private val repo = StarterRepository.create(app)
    override val store = RoutineStore.of(app)
    private val effects = RoutineSideEffects.of(app)
    override fun <T> around(change: () -> T): T = effects.around(change)
    override fun routinesPaused(): Boolean = EntitlementRepository.isPaused()
    override val mapper = DeviceUiMapper(MapperConfig(), AndroidLabelSource)

    override fun normalize(phrase: String?): String = repo.speechNormalize(phrase)

    override fun kindName(kind: StarterKind): String = StarterTexts.kindName(app, kind)

    override fun kindEnabled(kind: StarterKind): Boolean = KindMasterPrefs.isOn(app, kind)

    override fun servers(): List<EditorServer> = repo.serverList().orEmpty().map { it.toEditor() }

    override fun activeServer(): EditorServer? = repo.activeServer()?.toEditor()

    private fun ServerInfo.toEditor() = EditorServer(serverUniqueId, serverName, OldPin.of(this))

    private fun server(id: String?, name: String?): ServerInfo? =
        (SwitchExecutor.resolveServer(repo.serverList(), id, name, repo.activeServer()) as? TargetServer.Found)?.server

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
        RoutineDeviceReader.read(app, server(serverId, serverName), idx, isSceneOrGroup, done)
    }
}
