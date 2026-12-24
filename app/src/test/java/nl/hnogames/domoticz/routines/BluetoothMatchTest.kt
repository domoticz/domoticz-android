package nl.hnogames.domoticz.routines

import nl.hnogames.domoticz.containers.BluetoothInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothMatchTest {
    private val car = "AA:BB:CC:DD:EE:FF"

    private fun entry(id: String?, name: String?) = BluetoothInfo().apply {
        this.id = id
        this.name = name
    }

    @Test fun addressFormat() {
        assertTrue(BluetoothMatch.isAddress(car))
        assertTrue(BluetoothMatch.isAddress("aa:bb:cc:dd:ee:ff"))
        assertFalse(BluetoothMatch.isAddress("Car"))
        assertFalse(BluetoothMatch.isAddress("AA:BB:CC:DD:EE"))
        assertFalse(BluetoothMatch.isAddress("AA:BB:CC:DD:EE:FF:00"))
        assertFalse(BluetoothMatch.isAddress("GG:BB:CC:DD:EE:FF"))
        assertFalse(BluetoothMatch.isAddress(null))
    }

    @Test fun storedAddressMatchesTheDeviceAddressIgnoringCase() {
        assertTrue(BluetoothMatch.matches(car, "Car kit", car, "Anything"))
        assertTrue(BluetoothMatch.matches(car.lowercase(), "Car kit", car, null))
        assertTrue(BluetoothMatch.matches(car, null, car.lowercase(), null))
    }

    @Test fun storedAddressIgnoresTheName() {
        // the device has the name the entry carries, but another address: no match
        assertFalse(BluetoothMatch.matches(car, "Car kit", "11:22:33:44:55:66", "Car kit"))
        assertFalse(BluetoothMatch.matches(car, "Car kit", "11:22:33:44:55:66", car))
        assertFalse(BluetoothMatch.matches(car, "Car kit", null, "Car kit"))
    }

    @Test fun entryWithoutAddressFallsBackToTheName() {
        // saved by the old screen: the id is the device name (and so is the name)
        assertTrue(BluetoothMatch.matches("Car kit", "Car kit", car, "Car kit"))
        assertTrue(BluetoothMatch.matches("Car kit", "Car kit", null, "Car kit"))
        assertFalse(BluetoothMatch.matches("Car kit", "Car kit", car, "Other"))
        assertFalse(BluetoothMatch.matches("Car kit", "Car kit", null, null))
    }

    @Test fun oldRulesStillHoldForEntriesWithoutAddress() {
        // the name or the id equal to the device address, a renamed entry still found by its id
        assertTrue(BluetoothMatch.matches("Car kit", car, car, "Other"))
        assertTrue(BluetoothMatch.matches("Car kit", "My car", car, "Car kit"))
        assertFalse(BluetoothMatch.matches(null, null, car, "Car kit"))
    }

    @Test fun findPrefersTheEntryBoundToTheAddress() {
        val legacy = entry("Car kit", "Car kit")
        val bound = entry(car, "Car")
        assertSame(bound, BluetoothMatch.find(listOf(bound, legacy), car, "Car kit"))
        assertSame(bound, BluetoothMatch.find(listOf(legacy, bound), car, "Car kit"))
    }

    @Test fun findKeepsFindingLegacyEntries() {
        val legacy = entry("Car kit", "Car kit")
        val other = entry("11:22:33:44:55:66", "Other")
        assertSame(legacy, BluetoothMatch.find(listOf(other, legacy), car, "Car kit"))
        assertNull(BluetoothMatch.find(listOf(other, legacy), car, "Speaker"))
        assertNull(BluetoothMatch.find(emptyList(), car, "Car kit"))
    }

    @Test fun anEntryBoundToAnotherAddressIsNotFoundByName() {
        val other = entry("11:22:33:44:55:66", "Car kit")
        assertNull(BluetoothMatch.find(listOf(other), car, "Car kit"))
        assertEquals(other, BluetoothMatch.find(listOf(other), "11:22:33:44:55:66", null))
    }
}
