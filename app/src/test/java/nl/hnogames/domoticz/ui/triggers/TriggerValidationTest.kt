package nl.hnogames.domoticz.ui.triggers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerValidationTest {
    @Test fun duplicateBeaconNameRefused() {
        assertTrue(TriggerValidation.isDuplicateBeaconName(listOf("Door", "Shed"), "Shed"))
        assertTrue(TriggerValidation.isDuplicateBeaconName(listOf("Door", null), "  Door "))
        assertFalse(TriggerValidation.isDuplicateBeaconName(listOf("Door"), "door"))
        assertFalse(TriggerValidation.isDuplicateBeaconName(listOf("Door", null), null))
        assertFalse(TriggerValidation.isDuplicateBeaconName(listOf("", null), " "))
        assertFalse(TriggerValidation.isDuplicateBeaconName(emptyList(), "Door"))
    }
}
