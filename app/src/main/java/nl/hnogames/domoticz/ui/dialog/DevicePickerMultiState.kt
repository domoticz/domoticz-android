package nl.hnogames.domoticz.ui.dialog

/**
 * State of the multi-select device picker: the device list is loading, loaded, or could not be loaded (offline). The selection is a set
 * of idx strings, as stored by the preference; it is kept in every state, and idxs that are not in the loaded list stay selected, so
 * confirming never drops a device the list does not show (deleted, hidden or not loaded). Only a loaded list can be confirmed.
 */
sealed class DevicePickerMultiState {
    abstract val selected: Set<String>

    data class Loading(override val selected: Set<String>) : DevicePickerMultiState()
    data class Loaded(val rows: List<DevicePickerRow>, override val selected: Set<String>) : DevicePickerMultiState()
    data class Offline(val error: String?, override val selected: Set<String>) : DevicePickerMultiState()

    /** OK is allowed only with a loaded list, so a failed load can never save a selection. */
    val canConfirm: Boolean get() = this is Loaded

    fun isChecked(idx: Int): Boolean = idx.toString() in selected

    /** Flips [idx]; only a loaded list can be changed. */
    fun toggle(idx: Int): DevicePickerMultiState {
        if (this !is Loaded) return this
        val key = idx.toString()
        return copy(selected = if (key in selected) selected - key else selected + key)
    }

    fun loading(): DevicePickerMultiState = Loading(selected)
    fun loaded(rows: List<DevicePickerRow>): DevicePickerMultiState = Loaded(rows, selected)
    fun offline(error: String?): DevicePickerMultiState = Offline(error, selected)

    /** The idx strings to store; null unless the state can be confirmed. */
    fun result(): Set<String>? = if (canConfirm) selected else null

    companion object {
        /** Start state for a stored selection; blank entries are dropped. */
        fun start(stored: Collection<String>?): DevicePickerMultiState = Loading(stored.orEmpty().filter { it.isNotBlank() }.toSet())
    }
}
