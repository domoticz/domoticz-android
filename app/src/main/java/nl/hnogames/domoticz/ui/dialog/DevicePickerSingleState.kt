package nl.hnogames.domoticz.ui.dialog

/** What the single picker hands back for the tapped device. A protected device needs its password asked by the caller. */
data class DevicePickerResult(
    val idx: Int,
    val name: String,
    val isSceneOrGroup: Boolean,
    val isProtected: Boolean,
    val isSelector: Boolean,
    val levelNames: List<String>,
)

/**
 * State of the single device picker: loading, loaded, offline (retry loads again) or server missing (the entry's server is no longer
 * configured; nothing is loaded and nothing can be picked). Pure, so it is unit tested on the JVM.
 */
sealed class DevicePickerSingleState {
    object Loading : DevicePickerSingleState()
    /** [skipped]: devices left out only because the picker is for voice (locks, security, protected). */
    data class Loaded(val devices: List<DevicePickerResult>, val skipped: Int = 0) : DevicePickerSingleState() {
        /** One row per device; [DevicePickerRow.pos] is the index in [devices]. */
        val rows: List<DevicePickerRow> = devices.mapIndexed { pos, d -> DevicePickerRow(d.idx, d.name, "", pos) }
    }

    data class Offline(val error: String?) : DevicePickerSingleState()
    object ServerMissing : DevicePickerSingleState()

    /** Only a loaded list can be searched or picked from. */
    val canPick: Boolean get() = this is Loaded

    /** The result of a finished load; [devices] null means it failed. A missing server stays missing. */
    fun finished(devices: List<DevicePickerResult>?, error: String?, skipped: Int = 0): DevicePickerSingleState = when {
        this is ServerMissing -> this
        devices == null -> Offline(error)
        else -> Loaded(devices, skipped)
    }

    /** Retry is only possible from offline; it goes back to loading. */
    fun retry(): DevicePickerSingleState = if (this is Offline) Loading else this

    /** The rows that match [query] (see [DevicePickerFilter]); none unless loaded. */
    fun shown(query: String): List<DevicePickerRow> =
        if (this is Loaded) DevicePickerFilter.filter(rows, query) else emptyList()

    /** The device behind the tapped row at [position] of [shown]; null when out of range or not loaded. */
    fun pick(shown: List<DevicePickerRow>, position: Int): DevicePickerResult? =
        (this as? Loaded)?.let { DevicePickerFilter.resolve(shown, position, it.devices) }
}
