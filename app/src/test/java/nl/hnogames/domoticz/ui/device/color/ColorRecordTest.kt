package nl.hnogames.domoticz.ui.device.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorRecordTest {
    private val json = ColorSendPlan.Json(255, 0, 0, 50)
    private val hue = ColorSendPlan.Hue(0, 50, false)
    private val ok = """{"status":"OK"}"""
    private val err = """{"status":"ERR"}"""

    @Test
    fun onlyAFinalOkIsRecorded() {
        assertTrue(ColorRecord.shouldRecord(true, false, ok, hue))
        assertTrue(ColorRecord.shouldRecord(true, false, ok, json))
        assertTrue(ColorRecord.shouldRecord(true, false, ok, ColorSendPlan.Kelvin(40)))
        assertFalse(ColorRecord.shouldRecord(false, false, ok, hue))
    }

    @Test
    fun jsonFailingThenHueSucceedingRecordsOnce() {
        val steps = listOf(
            ColorRecord.decide(true, false, err, json),
            ColorRecord.decide(true, false, ok, ColorSendPlan.fallback(json)!!)
        )
        assertEquals(listOf(ColorRecord.Step.RETRY_AS_HUE, ColorRecord.Step.RECORD), steps)
        assertEquals(1, steps.count { it == ColorRecord.Step.RECORD })
    }

    @Test
    fun nothingIsRecordedOnAWrongCodeOrAFailure() {
        assertFalse(ColorRecord.shouldRecord(true, false, """{"status":"ERR","message":"WRONG CODE"}""", json))
        assertFalse(ColorRecord.shouldRecord(true, false, "WRONG CODE", hue))
        assertFalse(ColorRecord.shouldRecord(true, false, err, hue))
        assertFalse(ColorRecord.shouldRecord(true, false, err, ColorSendPlan.Kelvin(40)))
        assertFalse(ColorRecord.shouldRecord(true, true, null, hue))
        assertFalse(ColorRecord.shouldRecord(true, true, null, json))
        assertFalse(ColorRecord.shouldRecord(true, false, null, hue))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(true, false, err, hue))
    }

    @Test
    fun aLiveJsonColourIsRetriedAsHueButNeverRecorded() {
        assertEquals(ColorRecord.Step.RETRY_AS_HUE, ColorRecord.decide(false, false, err, json))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(false, false, ok, json))
    }
}
