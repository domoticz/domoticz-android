package nl.hnogames.domoticz.ui.device.detail

import org.junit.Assert.assertEquals
import org.junit.Test

class DetailStateTest {
    private val fav = DetailFixtures.toggle().copy(isFavorite = true)
    private val notFav = fav.withFavorite(false)

    @Test
    fun loadingAndMissingDoNotDependOnThePage() {
        for (close in listOf(false, true)) {
            assertEquals(DetailState.Loading, DetailStates.of(DetailLookup.Loading, close))
            assertEquals(DetailState.Close, DetailStates.of(DetailLookup.Missing, close))
        }
    }

    @Test
    fun aFoundDeviceIsShown() {
        assertEquals(DetailState.Show(fav), DetailStates.of(DetailLookup.Found(fav), true))
        assertEquals(DetailState.Show(fav), DetailStates.of(DetailLookup.Found(fav), false))
    }

    @Test
    fun theDashboardClosesWhenTheFavouriteIsRemoved() {
        assertEquals(DetailState.Close, DetailStates.of(DetailLookup.Found(notFav), true))
    }

    @Test
    fun otherPagesKeepTheSheetOpenWithoutAFavourite() {
        assertEquals(DetailState.Show(notFav), DetailStates.of(DetailLookup.Found(notFav), false))
    }

    @Test
    fun theOptimisticRemovalOnTheDashboardEndsInClose() {
        // the adapter's setFavorite(key, false) is model.withFavorite(false), reported as Found
        assertEquals(DetailState.Close, DetailStates.of(DetailLookup.Found(fav.withFavorite(false)), true))
    }
}
