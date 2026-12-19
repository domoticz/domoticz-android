package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerAddQrTest {
    private val withDevice = AddTriggerState(
        kind = TriggerKind.QR, captured = "68656C6C6F", deviceIdx = 7, deviceName = "Lamp", value = "Level 2", name = " Hall ",
    )

    @Test fun tilesCoverAllKindsAndOnlyWiredAreEnabled() {
        val tiles = TriggerAddQr.tiles()
        assertEquals(TriggerHubKinds.ORDER, tiles.map { it.kind })
        assertEquals(listOf(TriggerKind.NFC, TriggerKind.QR, TriggerKind.WIFI, TriggerKind.BLUETOOTH, TriggerKind.BEACON, TriggerKind.GEOFENCE, TriggerKind.SPEECH), tiles.filter { it.enabled }.map { it.kind })
        assertEquals(TriggerHubKinds.ORDER.toSet(), TriggerAddQr.tiles(TriggerHubKinds.ORDER.toSet()).filter { it.enabled }.map { it.kind }.toSet())
    }

    @Test fun existingFindsTheRowWithTheSameId() {
        val rows = listOf(row("AA"), row("BB"))
        assertEquals("BB", TriggerAddQr.existing(rows, "BB")?.draft?.key?.id)
        assertNull(TriggerAddQr.existing(rows, "CC"))
        assertNull(TriggerAddQr.existing(rows, null))
        assertNull(TriggerAddQr.existing(rows, ""))
    }

    @Test fun suggestionJoinsScannedTextAndDevice() {
        assertEquals("hello · Lamp", TriggerAddQr.suggestion(withDevice))
        assertEquals("hello", TriggerAddQr.suggestion(withDevice.copy(deviceIdx = 0, deviceName = "")))
    }

    @Test fun entryCarriesTheLinkedDevice() {
        val e = TriggerAddQr.entry(withDevice, "srv", "Home", "pw", turnOn = true)
        assertEquals("68656C6C6F", e.id)
        assertEquals("Hall", e.name)
        assertEquals(7, e.switchIdx)
        assertEquals("Lamp", e.switchName)
        assertEquals("Level 2", e.value)
        assertEquals("pw", e.switchPassword)
        assertEquals("srv", e.serverId)
        assertEquals("Home", e.serverName)
        assertTrue(e.isEnabled)
    }

    @Test fun entryStaysDisabledWhenTurnOnIsOff() {
        assertFalse(TriggerAddQr.entry(withDevice, null, null, null, turnOn = false).isEnabled)
    }

    @Test fun entryWithoutDeviceIsNeverEnabledAndHasNoLeftovers() {
        val e = TriggerAddQr.entry(withDevice.copy(deviceIdx = 0, deviceSkipped = true), null, null, "pw", turnOn = true)
        assertFalse(e.isEnabled)
        assertEquals(0, e.switchIdx)
        assertNull(e.switchName)
        assertNull(e.value)
        assertEquals("", e.switchPassword)
        assertFalse(e.isSceneOrGroup)
    }

    @Test fun noPasswordIsStoredAsEmpty() {
        assertEquals("", TriggerAddQr.entry(withDevice, null, null, null, true).switchPassword)
        assertEquals("", TriggerAddQr.entry(withDevice, null, null, "", true).switchPassword)
    }

    private fun row(id: String) = TriggerRow(TriggerDraft(TriggerKey(id, 0)), TriggerServerState.Active)

    @Test fun isValidIdAcceptsEvenHexOnly() {
        assertTrue(TriggerAddQr.isValidId("68656c6C6F"))
        assertFalse(TriggerAddQr.isValidId(null))
        assertFalse(TriggerAddQr.isValidId(""))
        assertFalse(TriggerAddQr.isValidId("ABC"))
        assertFalse(TriggerAddQr.isValidId("GG"))
        assertTrue(TriggerAddQr.isValidId("AB".repeat(4096)))
        assertFalse(TriggerAddQr.isValidId("AB".repeat(4097)))
    }

    @Test fun findSkipsEntriesWithoutAnId() {
        assertEquals(1, TriggerAddQr.find(listOf(null, "AA", null), "AA"))
        assertEquals(-1, TriggerAddQr.find(listOf(null, "AA"), "BB"))
        assertEquals(-1, TriggerAddQr.find(listOf("AA", null), null))
        assertEquals(-1, TriggerAddQr.find(listOf("", null), ""))
        assertEquals(-1, TriggerAddQr.find(emptyList(), "AA"))
    }
}
