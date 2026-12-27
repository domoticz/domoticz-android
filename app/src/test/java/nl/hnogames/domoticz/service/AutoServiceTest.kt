package nl.hnogames.domoticz.service

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoServiceTest {
    @Test
    fun onlyADebugBuildTakesEveryHost() {
        assertEquals(0, AutoService.allowedHosts(true))
        assertEquals(androidx.car.app.R.array.hosts_allowlist_sample, AutoService.allowedHosts(false))
    }
}
