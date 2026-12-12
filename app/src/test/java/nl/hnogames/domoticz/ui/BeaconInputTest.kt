package nl.hnogames.domoticz.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeaconInputTest {
    @Test fun emptyNumberIsZero() {
        assertEquals(0, BeaconInput.parseNumber(null))
        assertEquals(0, BeaconInput.parseNumber(""))
        assertEquals(0, BeaconInput.parseNumber("  "))
    }

    @Test fun numbersInRange() {
        assertEquals(0, BeaconInput.parseNumber("0"))
        assertEquals(42, BeaconInput.parseNumber("42"))
        assertEquals(65535, BeaconInput.parseNumber("65535"))
    }

    @Test fun numbersOutOfRangeOrMalformedAreNull() {
        assertNull(BeaconInput.parseNumber("65536"))
        assertNull(BeaconInput.parseNumber("99999999999999"))
        assertNull(BeaconInput.parseNumber("-1"))
        assertNull(BeaconInput.parseNumber("1.5"))
        assertNull(BeaconInput.parseNumber("abc"))
    }

    @Test fun uuidIsRequired() {
        assertFalse(BeaconInput.isUuidValid(null))
        assertFalse(BeaconInput.isUuidValid("  "))
        assertTrue(BeaconInput.isUuidValid("c5eac9cc-4643-4e2c-a368-a7f3d5a34341"))
    }
}
