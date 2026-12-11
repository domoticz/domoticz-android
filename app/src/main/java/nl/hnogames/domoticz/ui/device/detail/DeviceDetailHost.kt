package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/** What a page knows about the device of an open detail sheet. */
sealed interface DetailLookup {
    /** The page has no data yet (the first load is running, or the list is rebuilt). */
    data object Loading : DetailLookup

    /** The page has data and the device is not in it (removed, or the server changed). */
    data object Missing : DetailLookup

    data class Found(val model: DeviceUiModel) : DetailLookup
}

/**
 * What the detail sheet needs from the page it was opened on (Dashboard, Plan, Switches, Scenes): the current model of
 * a device, a way to send what the user did (through the same listener calls as the cards, so passwords, snackbars and
 * refreshes stay in the page), and the observers to hear when the model changes.
 */
interface DeviceDetailHost {
    fun detailLookup(key: DeviceKey): DetailLookup

    fun onDetailIntent(key: DeviceKey, intent: DetailIntent)

    fun detailObservers(): DetailObservers

    /**
     * True on a page that only lists favourites (the Dashboard): the sheet closes when its device stops being one,
     * see [DetailStates.of].
     */
    fun detailClosesWhenUnfavorited(): Boolean
}
