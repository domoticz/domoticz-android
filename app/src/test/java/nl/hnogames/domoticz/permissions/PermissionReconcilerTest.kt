package nl.hnogames.domoticz.permissions

import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionReconcilerTest {
    @Test
    fun shouldRestart_truthTable() {
        for (was in listOf(null, false, true)) for (usable in listOf(false, true)) for (enabled in listOf(false, true)) {
            val expected = was == false && usable && enabled
            assertEquals("was=$was usable=$usable enabled=$enabled", expected, shouldRestart(was, usable, enabled))
        }
    }

    @Test
    fun routineKindsRestWhilePremiumHasEnded() {
        val resting = Feature.values().filter { restsWithPremium(it, true) }
        assertEquals(
            listOf(Feature.GEOFENCE, Feature.WIFI_TRIGGER, Feature.BLUETOOTH_TRIGGER, Feature.BEACON,
                Feature.QR_SCAN, Feature.SPEECH).toSet(),
            resting.toSet(),
        )
        assertEquals(emptyList<Feature>(), Feature.values().filter { restsWithPremium(it, false) })
    }

    @Test
    fun shouldRestart_namedCases() {
        assertEquals(false, shouldRestart(null, true, true))
        assertEquals(true, shouldRestart(false, true, true))
        assertEquals(false, shouldRestart(false, true, false))
        assertEquals(false, shouldRestart(true, true, true))
        assertEquals(false, shouldRestart(false, false, true))
    }
}
