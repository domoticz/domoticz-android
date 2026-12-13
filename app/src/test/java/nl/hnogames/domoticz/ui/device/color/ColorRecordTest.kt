package nl.hnogames.domoticz.ui.device.color

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorRecordTest {
    private val json = ColorSendPlan.Json(255, 0, 0, 50)
    private val hue = ColorSendPlan.Hue(0, 50, false)
    private val ok = """{"status":"OK"}"""
    private val err = """{"status":"ERR"}"""

    @Test
    fun onlyAFinalOkIsRecorded() {
        assertEquals(ColorRecord.Step.RECORD, ColorRecord.decide(true, false, ok, hue))
        assertEquals(ColorRecord.Step.RECORD, ColorRecord.decide(true, false, ok, json))
        assertEquals(ColorRecord.Step.RECORD, ColorRecord.decide(true, false, ok, ColorSendPlan.Kelvin(40)))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(false, false, ok, hue))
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
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(true, false, """{"status":"ERR","message":"WRONG CODE"}""", json))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(true, false, "WRONG CODE", hue))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(true, false, err, hue))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(true, false, err, ColorSendPlan.Kelvin(40)))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(true, true, null, hue))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(true, true, null, json))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(true, false, null, hue))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(true, false, err, hue))
    }

    @Test
    fun aLiveJsonColourIsRetriedAsHueButNeverRecorded() {
        assertEquals(ColorRecord.Step.RETRY_AS_HUE, ColorRecord.decide(false, false, err, json))
        assertEquals(ColorRecord.Step.NONE, ColorRecord.decide(false, false, ok, json))
    }
}
