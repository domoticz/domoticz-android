package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.ui.triggers.TriggerAddNfc.Readiness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerAddNfcTest {
    private val f = AddTriggerFlow
    private val atCapture = f.next(f.chooseKind(f.start(), TriggerKind.NFC))
    private val withDevice = AddTriggerState(
        kind = TriggerKind.NFC, captured = "04A10F", deviceIdx = 7, deviceName = "Lamp", value = "Level 2", name = " Door tag ",
    )

    @Test fun readinessSaysOffAndMissingHardware() {
        assertEquals(Readiness.NO_HARDWARE, TriggerAddNfc.readiness(hasAdapter = false, enabled = false))
        assertEquals(Readiness.NO_HARDWARE, TriggerAddNfc.readiness(hasAdapter = false, enabled = true))
        assertEquals(Readiness.OFF, TriggerAddNfc.readiness(hasAdapter = true, enabled = false))
        assertEquals(Readiness.READY, TriggerAddNfc.readiness(hasAdapter = true, enabled = true))
    }

    @Test fun tagIdIsTheRuntimeFormat() {
        assertEquals("04A10F", TriggerAddNfc.tagId(byteArrayOf(0x04, 0xA1.toByte(), 0x0F)))
        assertNull(TriggerAddNfc.tagId(null))
        assertNull(TriggerAddNfc.tagId(ByteArray(0)))
    }

    @Test fun readerRunsOnlyOnTheNfcCaptureStepInFront() {
        assertEquals(AddStep.CAPTURE, atCapture.step)
        assertTrue(TriggerAddNfc.readerWanted(atCapture, true, Readiness.READY))
        assertFalse(TriggerAddNfc.readerWanted(atCapture, false, Readiness.READY))
        assertFalse(TriggerAddNfc.readerWanted(atCapture, true, Readiness.OFF))
        assertFalse(TriggerAddNfc.readerWanted(atCapture, true, Readiness.NO_HARDWARE))
        assertFalse(TriggerAddNfc.readerWanted(f.start(), true, Readiness.READY))
        assertFalse(TriggerAddNfc.readerWanted(f.next(f.capture(atCapture, "04A10F")), true, Readiness.READY))
        val qr = f.next(f.chooseKind(f.start(), TriggerKind.QR))
        assertFalse(TriggerAddNfc.readerWanted(qr, true, Readiness.READY))
    }

    @Test fun readingATagMovesOnAndAnEmptyReadDoesNot() {
        assertFalse(f.canAdvance(atCapture))
        val s = f.next(f.capture(atCapture, "04A10F"))
        assertEquals(AddStep.ACTION, s.step)
        assertEquals("04A10F", s.captured)
        assertEquals(AddStep.CAPTURE, f.next(f.capture(atCapture, " ")).step)
    }

    @Test fun repeatReadsOfOneTouchAreIgnored() {
        assertFalse(TriggerAddNfc.isRepeat(null, 0, "AA", 100))
        assertTrue(TriggerAddNfc.isRepeat("AA", 1000, "AA", 1500))
        assertFalse(TriggerAddNfc.isRepeat("AA", 1000, "BB", 1500))
        assertFalse(TriggerAddNfc.isRepeat("AA", 1000, "AA", 1000 + TriggerAddNfc.REPEAT_MS))
        assertFalse(TriggerAddNfc.isRepeat("AA", 1000, "AA", 500))
    }

    @Test fun alreadyStoredTagIsFoundById() {
        val rows = listOf(TriggerRow(TriggerDraft(TriggerKey("04A10F", 0)), TriggerServerState.Active))
        assertEquals("04A10F", TriggerAddQr.existing(rows, TriggerAddNfc.tagId(byteArrayOf(0x04, 0xA1.toByte(), 0x0F)))?.draft?.key?.id)
        assertNull(TriggerAddQr.existing(rows, "04A10E"))
    }

    @Test fun suggestionJoinsTagIdAndDevice() {
        assertEquals("04A10F · Lamp", TriggerAddNfc.suggestion(withDevice))
        assertEquals("04A10F", TriggerAddNfc.suggestion(withDevice.copy(deviceIdx = 0, deviceName = "")))
    }

    @Test fun entryCarriesTheTagAndDevice() {
        val e = TriggerAddNfc.entry(withDevice, "srv", "Home", "pw", turnOn = true)
        assertEquals("04A10F", e.id)
        assertEquals("Door tag", e.name)
        assertEquals(7, e.switchIdx)
        assertEquals("Lamp", e.switchName)
        assertEquals("Level 2", e.value)
        assertEquals("pw", e.switchPassword)
        assertEquals("srv", e.serverId)
        assertTrue(e.isEnabled)
    }

    @Test fun entryWithoutDeviceOrTurnOnIsNeverEnabled() {
        assertFalse(TriggerAddNfc.entry(withDevice, null, null, null, turnOn = false).isEnabled)
        val e = TriggerAddNfc.entry(withDevice.copy(deviceIdx = 0, deviceSkipped = true), null, null, "pw", turnOn = true)
        assertFalse(e.isEnabled)
        assertEquals(0, e.switchIdx)
        assertNull(e.switchName)
        assertEquals("", e.switchPassword)
    }
}
