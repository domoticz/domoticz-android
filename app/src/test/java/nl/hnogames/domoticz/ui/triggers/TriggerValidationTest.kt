package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.ui.triggers.TriggerValidation.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerValidationTest {
    private fun keys(vararg ids: String?) = ids.mapIndexed { i, s -> TriggerKey(s, i) }

    @Test fun name() {
        assertEquals(Problem.BLANK_NAME, TriggerValidation.nameProblem(null))
        assertEquals(Problem.BLANK_NAME, TriggerValidation.nameProblem("  "))
        assertNull(TriggerValidation.nameProblem("x"))
    }

    @Test fun radiusBounds() {
        assertEquals(Problem.BAD_RADIUS, TriggerValidation.radiusProblem(49))
        assertEquals(Problem.BAD_RADIUS, TriggerValidation.radiusProblem(10001))
        assertEquals(Problem.BAD_RADIUS, TriggerValidation.radiusProblem(null))
        assertNull(TriggerValidation.radiusProblem(50))
        assertNull(TriggerValidation.radiusProblem(10000))
        assertNull(TriggerValidation.radiusProblem(TriggerRadius.DEFAULT))
    }

    @Test fun duplicateExactForNonSpeech() {
        assertTrue(TriggerValidation.isDuplicate(TriggerKind.NFC, keys("a", "b"), "b"))
        assertFalse(TriggerValidation.isDuplicate(TriggerKind.NFC, keys("a", "b"), "B"))
        assertFalse(TriggerValidation.isDuplicate(TriggerKind.NFC, keys("a", null), null))
    }

    @Test fun duplicateSpeechIsNormalized() {
        assertTrue(TriggerValidation.isDuplicate(TriggerKind.SPEECH, keys("lights on"), "  Lights   ON! "))
        assertFalse(TriggerValidation.isDuplicate(TriggerKind.SPEECH, keys("lights on"), "lights off"))
    }

    @Test fun validateNewCollectsProblems() {
        assertTrue(TriggerValidation.validateNew(TriggerKind.WIFI, "n", "ssid", keys("x")).isEmpty())
        assertEquals(
            listOf(Problem.BLANK_NAME, Problem.DUPLICATE),
            TriggerValidation.validateNew(TriggerKind.WIFI, " ", "x", keys("x")),
        )
        assertEquals(
            listOf(Problem.BAD_RADIUS),
            TriggerValidation.validateNew(TriggerKind.GEOFENCE, "n", "1", keys("2"), radius = 10),
        )
        assertTrue(TriggerValidation.validateNew(TriggerKind.GEOFENCE, "n", "1", keys("2"), radius = 400).isEmpty())
        assertEquals(
            listOf(Problem.BAD_RADIUS),
            TriggerValidation.validateNew(TriggerKind.GEOFENCE, "n", "1", keys("2"), radius = null),
        )
        // radius is only checked for a geofence
        assertTrue(TriggerValidation.validateNew(TriggerKind.WIFI, "n", "s", emptyList(), radius = 1).isEmpty())
    }

    @Test fun duplicateBeaconNameRefused() {
        assertTrue(TriggerValidation.isDuplicateBeaconName(listOf("Door", "Shed"), "Shed"))
        assertTrue(TriggerValidation.isDuplicateBeaconName(listOf("Door", null), "  Door "))
        assertFalse(TriggerValidation.isDuplicateBeaconName(listOf("Door"), "door"))
        assertFalse(TriggerValidation.isDuplicateBeaconName(listOf("Door", null), null))
        assertFalse(TriggerValidation.isDuplicateBeaconName(listOf("", null), " "))
        assertFalse(TriggerValidation.isDuplicateBeaconName(emptyList(), "Door"))
    }

    @Test fun validateNewBeaconChecksNameOnlyForBeacons() {
        assertEquals(
            listOf(Problem.DUPLICATE_BEACON_NAME),
            TriggerValidation.validateNew(TriggerKind.BEACON, "Door", "uuid-2", keys("uuid-1"), existingBeaconNames = listOf("Door")),
        )
        assertEquals(
            listOf(Problem.DUPLICATE, Problem.DUPLICATE_BEACON_NAME),
            TriggerValidation.validateNew(TriggerKind.BEACON, "Door", "uuid-1", keys("uuid-1"), existingBeaconNames = listOf("Door")),
        )
        assertTrue(TriggerValidation.validateNew(TriggerKind.BEACON, "Shed", "uuid-2", keys("uuid-1"), existingBeaconNames = listOf("Door")).isEmpty())
        assertTrue(TriggerValidation.validateNew(TriggerKind.NFC, "Door", "b", keys("a"), existingBeaconNames = listOf("Door")).isEmpty())
    }
}
