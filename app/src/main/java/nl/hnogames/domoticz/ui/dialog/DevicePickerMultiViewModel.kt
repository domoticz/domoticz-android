package nl.hnogames.domoticz.ui.dialog

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import java.util.ArrayList

/**
 * Holds the state of [DevicePickerMultiFragment] over a rotation: fetches the device list once when the picker opens (all devices, like the
 * old Wear preference did; names starting with [Domoticz.HIDDEN_CHARACTER] are skipped), and again on [retry]. The selection is kept in the
 * saved state as well, so it also survives the process being killed while the dialog is open.
 */
class DevicePickerMultiViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val _state = MutableLiveData<DevicePickerMultiState>()
    val state: LiveData<DevicePickerMultiState> get() = _state
    private var fetching = false

    /** Sets the start selection and starts the first load; only the first call does anything. */
    fun start(stored: Collection<String>) {
        if (_state.value != null) return
        val selected = savedSelection(saved.get<Any>(KEY_SELECTED)) ?: stored
        _state.value = DevicePickerMultiState.start(selected)
        load()
    }

    fun toggle(idx: Int) {
        val next = _state.value?.toggle(idx) ?: return
        update(next)
    }

    fun retry() {
        val s = _state.value as? DevicePickerMultiState.Offline ?: return
        update(s.loading())
        load()
    }

    private fun update(next: DevicePickerMultiState) {
        _state.value = next
        saved[KEY_SELECTED] = ArrayList(next.selected)
    }

    private fun load() {
        if (fetching) return
        fetching = true
        try {
            StaticHelper.getDomoticz(getApplication()).getDevices(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) = finish(mDevicesInfo, null)
                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {}
                override fun onError(error: Exception?) = finish(null, error?.message ?: "")
            }, 0, "all")
        } catch (e: Exception) {
            finish(null, e.message ?: "")
        }
    }

    private fun finish(devices: List<DevicesInfo>?, error: String?) {
        fetching = false
        val current = _state.value ?: return
        _state.postValue(
            if (devices == null) current.offline(error)
            else current.loaded(
                devices.filter { it.name?.startsWith(Domoticz.HIDDEN_CHARACTER) != true }
                    .mapIndexed { pos, d -> DevicePickerRow(d.idx, d.name ?: "", d.type ?: "", pos) },
            ),
        )
    }

    internal companion object {
        /** Not "selected": the fragment arguments use that key (as a String[]) and seed this handle. */
        const val KEY_SELECTED = "picker_selected"
    }
}

/** The selection kept in the saved state, or null when there is none or it is not a list (then the stored one is used). */
internal fun savedSelection(value: Any?): List<String>? = (value as? List<*>)?.filterIsInstance<String>()
