package nl.hnogames.domoticz.ui.dialog

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Utils.ServerUtil
import java.util.ArrayList

/**
 * Holds the state of [DevicePickerSingleFragment] over a rotation. It resolves the entry's server (an unscoped entry uses the active one)
 * and loads that server's devices through [WidgetDomoticz.forServer], so the app's active server and session are never touched. Only
 * devices a trigger can switch are offered (see [DevicePickerPickable]; [voice] narrows that for voice triggers). Create it and call [start] / [retry] on the main thread.
 */
class DevicePickerSingleViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableLiveData<DevicePickerSingleState>()
    val state: LiveData<DevicePickerSingleState> get() = _state
    private var server: ServerInfo? = null
    private var fetching = false
    private var voice = false
    private var sensors = false

    /** Resolves the server and starts the first load; only the first call does anything. */
    fun start(serverId: String?, serverName: String?, voice: Boolean = false, sensors: Boolean = false) {
        if (_state.value != null) return
        this.voice = voice
        this.sensors = sensors
        val util = ServerUtil(getApplication<Application>())
        val resolved = TriggerExecutor.resolveServer(util.serverList, serverId, serverName, util.activeServer)
        server = (resolved as? TriggerServer.Found)?.server
        if (server == null) {
            _state.value = DevicePickerSingleState.ServerMissing
            return
        }
        _state.value = DevicePickerSingleState.Loading
        load()
    }

    fun retry() {
        val current = _state.value ?: return
        val next = current.retry()
        if (next === current) return
        _state.value = next
        load()
    }

    private fun load() {
        val target = server ?: return
        if (fetching) return
        fetching = true
        try {
            WidgetDomoticz.forServer(getApplication(), target).getDevices(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) = finish(mDevicesInfo, null)
                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {}
                override fun onError(error: Exception?) = finish(null, error?.javaClass?.simpleName ?: "")
            }, 0, "all")
        } catch (e: Exception) {
            finish(null, e.javaClass.simpleName)
        }
    }

    private fun finish(devices: List<DevicesInfo>?, error: String?) {
        fetching = false
        val current = _state.value ?: return
        val pick = devices?.let {
            if (sensors) DevicePickerPickable.sensors(it) else DevicePickerPickable.pickable(it, voice)
        }
        _state.postValue(current.finished(pick?.devices, error, pick?.skipped ?: 0))
    }
}
