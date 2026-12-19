package nl.hnogames.domoticz.ui.triggers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerHubEntryTest {
    @Test fun onlyPremiumOrARestoredHubIsAllowed() {
        assertTrue(TriggerHubEntry.allowed(premium = true, restored = false))
        assertTrue(TriggerHubEntry.allowed(premium = true, restored = true))
        assertTrue(TriggerHubEntry.allowed(premium = false, restored = true))
        assertFalse(TriggerHubEntry.allowed(premium = false, restored = false))
    }
}
