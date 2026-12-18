package nl.hnogames.domoticz.ui.device.range

import nl.hnogames.domoticz.ui.device.history.WriteOutcome
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidRangeWriterTest {
    @Test
    fun onlyStatusOkIsOk() {
        assertEquals(WriteOutcome.Ok, AndroidRangeWriter.outcomeOf("""{"status":"OK","title":"SetUsed"}"""))
        assertEquals(WriteOutcome.Refused("x"), AndroidRangeWriter.outcomeOf("""{"status":"ERR","message":"x"}"""))
        assertEquals(WriteOutcome.Refused(""), AndroidRangeWriter.outcomeOf("""{"status":"ERR"}"""))
        assertEquals(WriteOutcome.Refused(""), AndroidRangeWriter.outcomeOf(null))
        assertEquals(WriteOutcome.Refused(""), AndroidRangeWriter.outcomeOf("not json"))
    }

    @Test
    fun http403IsForbiddenOtherErrorsAreNot() {
        val forbidden = com.android.volley.VolleyError(com.android.volley.NetworkResponse(403, ByteArray(0), false, 0L, emptyList()))
        assertEquals(WriteOutcome.Failed(forbidden, true), AndroidRangeWriter.failedOf(forbidden))
        val boom = RuntimeException("x")
        assertEquals(WriteOutcome.Failed(boom, false), AndroidRangeWriter.failedOf(boom))
        assertEquals(WriteOutcome.Failed(null, false), AndroidRangeWriter.failedOf(null))
    }

    @Test
    fun aServerSwitchIsAFailure() {
        assertEquals(FetchOutcome.Missing, AndroidRangeWriter.sameServer("a", "a", FetchOutcome.Missing))
        assertTrue(AndroidRangeWriter.sameServer("a", "b", FetchOutcome.Missing) is FetchOutcome.Failed)
    }

    private fun device(color: Any?, withColor: Boolean = true): DevicesInfo {
        val o = JSONObject().put("idx", "7").put("Name", "Garden").put("Description", "north").put("Type", "Temp")
        if (withColor) o.put("Color", color)
        return DevicesInfo(o)
    }

    @Test
    fun theFetchedDeviceCarriesNameDescriptionAndRawColor() {
        val raw = """{"temp":[{"from":0,"to":5}]}"""
        assertEquals(FetchOutcome.Found(FreshDevice("Garden", "north", raw)), AndroidRangeWriter.fetchOutcomeOf(device(raw)))
        assertEquals(FetchOutcome.Found(FreshDevice("Garden", "north", "")), AndroidRangeWriter.fetchOutcomeOf(device("")))
        assertEquals(FetchOutcome.Found(FreshDevice("Garden", "north", "")), AndroidRangeWriter.fetchOutcomeOf(device(null, false)))
        assertEquals(FetchOutcome.Missing, AndroidRangeWriter.fetchOutcomeOf(null))
    }
}
