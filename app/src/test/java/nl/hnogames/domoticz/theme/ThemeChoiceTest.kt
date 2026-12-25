package nl.hnogames.domoticz.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeChoiceTest {
    @Test
    fun pausedShowsTheDefaultAndRenewalTheStoredOne() {
        AppTheme.values().forEach {
            assertEquals(AppTheme.DEFAULT, ThemeManager.themeFor(it, paused = true))
            assertEquals(it, ThemeManager.themeFor(it, paused = false))
        }
    }
}
