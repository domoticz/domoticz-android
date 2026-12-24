package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterAddQrTest {
    private val withDevice = AddStarterState(
        kind = StarterKind.QR, captured = "68656C6C6F", name = " Hall ",
    )

    @Test fun tilesCoverAllKindsAndOnlyWiredAreEnabled() {
        val tiles = StarterAddQr.tiles()
        assertEquals(HubKinds.ORDER, tiles.map { it.kind })
        assertEquals(listOf(StarterKind.NFC, StarterKind.QR, StarterKind.WIFI, StarterKind.BLUETOOTH, StarterKind.BEACON, StarterKind.GEOFENCE, StarterKind.SPEECH), tiles.filter { it.enabled }.map { it.kind })
        assertEquals(HubKinds.ORDER.toSet(), StarterAddQr.tiles(HubKinds.ORDER.toSet()).filter { it.enabled }.map { it.kind }.toSet())
    }

    @Test fun suggestionIsTheScannedText() {
        assertEquals("hello", StarterAddQr.suggestion(withDevice))
    }

    @Test fun entryCarriesTheCodeAndName() {
        val e = StarterAddQr.entry(withDevice)
        assertEquals("68656C6C6F", e.id)
        assertEquals("Hall", e.name)
    }

    @Test fun isValidIdAcceptsEvenHexOnly() {
        assertTrue(StarterAddQr.isValidId("68656c6C6F"))
        assertFalse(StarterAddQr.isValidId(null))
        assertFalse(StarterAddQr.isValidId(""))
        assertFalse(StarterAddQr.isValidId("ABC"))
        assertFalse(StarterAddQr.isValidId("GG"))
        assertTrue(StarterAddQr.isValidId("AB".repeat(4096)))
        assertFalse(StarterAddQr.isValidId("AB".repeat(4097)))
    }
}
