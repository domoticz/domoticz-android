package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceUiModel

/** What the open detail sheet shows for what its host knows. */
sealed interface DetailState {
    /** The page has no data yet: the sheet shows a progress indicator. */
    data object Loading : DetailState

    /** The sheet has nothing left to show and closes. */
    data object Close : DetailState

    data class Show(val model: DeviceUiModel) : DetailState
}

/** Pure decision of the sheet, so closing is tested on the JVM. */
object DetailStates {
    /**
     * [closeWhenNotFavorite] is true on the Dashboard, which only lists favourites: the optimistic removal of the
     * favourite leaves the model found with its flag off, and the sheet closes then, as it does when the device is gone.
     */
    @JvmStatic
    fun of(lookup: DetailLookup, closeWhenNotFavorite: Boolean): DetailState = when (lookup) {
        DetailLookup.Loading -> DetailState.Loading
        DetailLookup.Missing -> DetailState.Close
        is DetailLookup.Found ->
            if (closeWhenNotFavorite && !lookup.model.isFavorite) DetailState.Close else DetailState.Show(lookup.model)
    }
}
