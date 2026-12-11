package nl.hnogames.domoticz.adapters

import org.junit.Assert.assertEquals
import org.junit.Test

/** The sort names are the keys the saved sort order of a page is stored under; renaming one would lose the saved order. */
class SensorCardAdaptersTest {
    @Test
    fun theSortNamesAreThoseOfTheLegacyPages() {
        assertEquals("temperature", TemperatureCardAdapter.SORT_NAME)
        assertEquals("utilities", UtilityCardAdapter.SORT_NAME)
        assertEquals("weather", WeatherCardAdapter.SORT_NAME)
    }
}
