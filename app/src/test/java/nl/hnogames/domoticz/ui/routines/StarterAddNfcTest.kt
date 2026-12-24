package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.ui.routines.StarterAddNfc.Readiness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterAddNfcTest {
    private val f = AddStarterFlow
    private val atCapture = f.next(f.chooseKind(f.start(), StarterKind.NFC))
    private val withDevice = AddStarterState(
        kind = StarterKind.NFC, captured = "04A10F", name = " Door tag ",
    )

    @Test fun readinessSaysOffAndMissingHardware() {
        assertEquals(Readiness.NO_HARDWARE, StarterAddNfc.readiness(hasAdapter = false, enabled = false))
        assertEquals(Readiness.NO_HARDWARE, StarterAddNfc.readiness(hasAdapter = false, enabled = true))
        assertEquals(Readiness.OFF, StarterAddNfc.readiness(hasAdapter = true, enabled = false))
        assertEquals(Readiness.READY, StarterAddNfc.readiness(hasAdapter = true, enabled = true))
    }

    @Test fun tagIdIsTheRuntimeFormat() {
        assertEquals("04A10F", StarterAddNfc.tagId(byteArrayOf(0x04, 0xA1.toByte(), 0x0F)))
        assertNull(StarterAddNfc.tagId(null))
        assertNull(StarterAddNfc.tagId(ByteArray(0)))
    }

    @Test fun readerRunsOnlyOnTheNfcCaptureStepInFront() {
        assertEquals(AddStep.CAPTURE, atCapture.step)
        assertTrue(StarterAddNfc.readerWanted(atCapture, true, Readiness.READY))
        assertFalse(StarterAddNfc.readerWanted(atCapture, false, Readiness.READY))
        assertFalse(StarterAddNfc.readerWanted(atCapture, true, Readiness.OFF))
        assertFalse(StarterAddNfc.readerWanted(atCapture, true, Readiness.NO_HARDWARE))
        assertFalse(StarterAddNfc.readerWanted(f.start(), true, Readiness.READY))
        assertFalse(StarterAddNfc.readerWanted(f.next(f.capture(atCapture, "04A10F")), true, Readiness.READY))
        val qr = f.next(f.chooseKind(f.start(), StarterKind.QR))
        assertFalse(StarterAddNfc.readerWanted(qr, true, Readiness.READY))
    }

    @Test fun readingATagMovesOnAndAnEmptyReadDoesNot() {
        assertFalse(f.canAdvance(atCapture))
        val s = f.next(f.capture(atCapture, "04A10F"))
        assertEquals(AddStep.NAME_REVIEW, s.step)
        assertEquals("04A10F", s.captured)
        assertEquals(AddStep.CAPTURE, f.next(f.capture(atCapture, " ")).step)
    }

    @Test fun repeatReadsOfOneTouchAreIgnored() {
        assertFalse(StarterAddNfc.isRepeat(null, 0, "AA", 100))
        assertTrue(StarterAddNfc.isRepeat("AA", 1000, "AA", 1500))
        assertFalse(StarterAddNfc.isRepeat("AA", 1000, "BB", 1500))
        assertFalse(StarterAddNfc.isRepeat("AA", 1000, "AA", 1000 + StarterAddNfc.REPEAT_MS))
        assertFalse(StarterAddNfc.isRepeat("AA", 1000, "AA", 500))
    }

    @Test fun suggestionIsTheTagId() {
        assertEquals("04A10F", StarterAddNfc.suggestion(withDevice))
    }

    @Test fun entryCarriesTheTagAndName() {
        val e = StarterAddNfc.entry(withDevice)
        assertEquals("04A10F", e.id)
        assertEquals("Door tag", e.name)
    }
}
