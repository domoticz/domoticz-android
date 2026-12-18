package nl.hnogames.domoticz.ui.device.range

import nl.hnogames.domoticz.ui.device.history.WriteOutcome

/** A device as the server has it now: what the save needs to merge the ranges and to keep name and description. */
data class FreshDevice(val name: String, val description: String, val color: String)

/** What a fetch of one device came to. */
sealed interface FetchOutcome {
    data class Found(val device: FreshDevice) : FetchOutcome

    /** The server answered, but has no such device. */
    data object Missing : FetchOutcome

    data class Failed(val error: Exception?) : FetchOutcome
}

/** Fetches one device fresh from the server. The callback runs on the main thread. */
fun interface RangeFetch {
    fun fetch(idx: Int, cb: (FetchOutcome) -> Unit)
}

/** Writes the `Color` field of a device on the server. The callback runs on the main thread. */
fun interface RangeWriter {
    /** Sends [colorJson] (empty clears the ranges) with the [name] and [description] the device has. */
    fun setRanges(idx: Int, name: String, description: String, colorJson: String, cb: (WriteOutcome) -> Unit)
}
