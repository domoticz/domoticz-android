package nl.hnogames.domoticz.service

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoServiceTest {
    @Test
    fun onlyADebugBuildTakesEveryHost() {
        assertEquals(0, AutoService.allowedHosts(true))
        assertEquals(androidx.car.app.R.array.hosts_allowlist_sample, AutoService.allowedHosts(false))
    }

    @Test
    fun aReleaseBuildGetsTheValidatorOfTheList() {
        fun validator(debug: Boolean) = AutoService.hostValidator(debug, "every") { "list $it" }
        assertEquals("every", validator(true))
        assertEquals("list ${androidx.car.app.R.array.hosts_allowlist_sample}", validator(false))
    }
}
