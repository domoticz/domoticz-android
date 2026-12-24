package nl.hnogames.domoticz.ui.routines

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterValidationTest {
    @Test fun duplicateBeaconNameRefused() {
        assertTrue(StarterValidation.isDuplicateBeaconName(listOf("Door", "Shed"), "Shed"))
        assertTrue(StarterValidation.isDuplicateBeaconName(listOf("Door", null), "  Door "))
        assertFalse(StarterValidation.isDuplicateBeaconName(listOf("Door"), "door"))
        assertFalse(StarterValidation.isDuplicateBeaconName(listOf("Door", null), null))
        assertFalse(StarterValidation.isDuplicateBeaconName(listOf("", null), " "))
        assertFalse(StarterValidation.isDuplicateBeaconName(emptyList(), "Door"))
    }
}
