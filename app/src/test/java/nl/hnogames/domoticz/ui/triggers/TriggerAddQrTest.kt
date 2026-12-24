package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerAddQrTest {
    private val withDevice = AddTriggerState(
        kind = TriggerKind.QR, captured = "68656C6C6F", name = " Hall ",
    )

    @Test fun tilesCoverAllKindsAndOnlyWiredAreEnabled() {
        val tiles = TriggerAddQr.tiles()
        assertEquals(TriggerHubKinds.ORDER, tiles.map { it.kind })
        assertEquals(listOf(TriggerKind.NFC, TriggerKind.QR, TriggerKind.WIFI, TriggerKind.BLUETOOTH, TriggerKind.BEACON, TriggerKind.GEOFENCE, TriggerKind.SPEECH), tiles.filter { it.enabled }.map { it.kind })
        assertEquals(TriggerHubKinds.ORDER.toSet(), TriggerAddQr.tiles(TriggerHubKinds.ORDER.toSet()).filter { it.enabled }.map { it.kind }.toSet())
    }

    @Test fun suggestionIsTheScannedText() {
        assertEquals("hello", TriggerAddQr.suggestion(withDevice))
    }

    @Test fun entryCarriesTheCodeAndName() {
        val e = TriggerAddQr.entry(withDevice)
        assertEquals("68656C6C6F", e.id)
        assertEquals("Hall", e.name)
    }

    @Test fun isValidIdAcceptsEvenHexOnly() {
        assertTrue(TriggerAddQr.isValidId("68656c6C6F"))
        assertFalse(TriggerAddQr.isValidId(null))
        assertFalse(TriggerAddQr.isValidId(""))
        assertFalse(TriggerAddQr.isValidId("ABC"))
        assertFalse(TriggerAddQr.isValidId("GG"))
        assertTrue(TriggerAddQr.isValidId("AB".repeat(4096)))
        assertFalse(TriggerAddQr.isValidId("AB".repeat(4097)))
    }
}
