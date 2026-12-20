package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechSavedTest {
    private fun roundTrip(s: SpeechUiState) = SpeechSaved.decode(SpeechSaved.encode(s))
    private val choices = listOf(
        VoiceChoice(VoiceKey(VoiceTargetKind.DEVICE, 1), "Lamp"),
        VoiceChoice(VoiceKey(VoiceTargetKind.SCENE, 7), "Movie"),
    )

    @Test fun askingRoundTrips() {
        val a = SpeechUiState.Asking("turn on lamp", VoiceIntent.OFF, choices, "srv", "Home")
        assertEquals(a, roundTrip(a))
        val b = SpeechUiState.Asking("turn on lamp", VoiceIntent.ON, choices, null, null)
        assertEquals(b, roundTrip(b))
    }

    @Test fun refusedRoundTrips() {
        for (r in VoiceRefusal.values()) assertEquals(SpeechUiState.Refused("Front door", r), roundTrip(SpeechUiState.Refused("Front door", r)))
    }

    @Test fun capturedKeepsThePhrase() {
        assertEquals(SpeechUiState.Captured("my phrase", true), roundTrip(SpeechUiState.Captured("my phrase", true)))
        assertEquals(SpeechUiState.Captured("my phrase", false), roundTrip(SpeechUiState.Captured("my phrase", false)))
    }

    @Test fun failedRoundTrips() {
        for (a in SpeechAction.values()) {
            val f = SpeechUiState.Failed("Lamp", a, "ERR")
            assertEquals(f, roundTrip(f))
        }
        assertEquals(SpeechUiState.Failed("Lamp", SpeechAction.ON, ""), roundTrip(SpeechUiState.Failed("Lamp", SpeechAction.ON, "")))
    }

    @Test fun notUnderstoodKeepsNoSuggestions() {
        val n = SpeechUiState.NotUnderstood("lam", listOf(SpeechInfo().apply { name = "lamp"; switchPassword = "secret" }))
        val saved = SpeechSaved.encode(n)!!
        assertTrue(!saved.contains("secret"))
        assertEquals(SpeechUiState.NotUnderstood("lam", emptyList()), SpeechSaved.decode(saved))
    }

    @Test fun inProgressAndOtherStatesAreNotSaved() {
        val others = listOf(
            SpeechUiState.Idle, SpeechUiState.Listening, SpeechUiState.Processing,
            SpeechUiState.Sending("Lamp", SpeechAction.ON), SpeechUiState.Sent("Lamp", SpeechAction.ON),
            SpeechUiState.Sent("Lamp", SpeechAction.ON, "40 %", 5_000L), SpeechUiState.UndoSending("Lamp", "40 %"),
            SpeechUiState.Undone("Lamp"), SpeechUiState.UndoFailed("Lamp", "x"),
            SpeechUiState.Disabled("x"), SpeechUiState.Error(SpeechErrorKind.RETRY), SpeechUiState.Unavailable, SpeechUiState.NoPermission,
        )
        for (s in others) {
            assertNull(s.toString(), SpeechSaved.encode(s))
            assertEquals(s.toString(), SpeechUiState.Idle, roundTrip(s))
        }
    }

    @Test fun garbageIsIdle() {
        for (bad in listOf(null, "", "x", "{", "[]", "{}", "null", "{\"v\":1}", "{\"v\":1,\"t\":\"other\"}"))
            assertEquals(bad, SpeechUiState.Idle, SpeechSaved.decode(bad))
    }

    @Test fun anotherVersionIsIdle() {
        val json = JSONObject(SpeechSaved.encode(SpeechUiState.Refused("Lock", VoiceRefusal.LOCK))!!)
        assertNotNull(json)
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(json.put("v", 2).toString()))
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(json.put("v", 0).toString()))
    }

    @Test fun unknownEnumIsIdle() {
        val refused = JSONObject(SpeechSaved.encode(SpeechUiState.Refused("Lock", VoiceRefusal.LOCK))!!)
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(refused.put("reason", "WHO").toString()))
        val failed = JSONObject(SpeechSaved.encode(SpeechUiState.Failed("L", SpeechAction.ON, ""))!!)
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(failed.put("action", "SIDEWAYS").toString()))
        val asking = JSONObject(SpeechSaved.encode(SpeechUiState.Asking("h", VoiceIntent.ON, choices, null, null))!!)
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(JSONObject(asking.toString()).put("intent", "SIDEWAYS").toString()))
        val kind = JSONObject(asking.toString())
        kind.getJSONArray("choices").getJSONObject(0).put("k", "PLANET")
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(kind.toString()))
    }

    @Test fun askingWithNoChoicesIsIdle() {
        val asking = JSONObject(SpeechSaved.encode(SpeechUiState.Asking("h", VoiceIntent.ON, choices, null, null))!!)
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(asking.put("choices", org.json.JSONArray()).toString()))
    }

    @Test fun limits() {
        val many = (1..10).map { VoiceChoice(VoiceKey(VoiceTargetKind.DEVICE, it), "N$it") }
        val long = "h".repeat(500)
        val a = roundTrip(SpeechUiState.Asking(long, VoiceIntent.ON, many, "srv", null)) as SpeechUiState.Asking
        assertEquals(SpeechSaved.MAX_HEARD, a.heard.length)
        assertEquals(SpeechSaved.MAX_CHOICES, a.choices.size)
        assertEquals(many.take(3), a.choices)
        // a stored string that is over the limits is cut when read, too
        val stored = JSONObject(SpeechSaved.encode(SpeechUiState.Asking("h", VoiceIntent.ON, choices, null, null))!!)
        stored.put("heard", long)
        val arr = stored.getJSONArray("choices")
        for (i in 0 until 6) arr.put(JSONObject().put("k", "DEVICE").put("i", i + 10).put("n", "x"))
        val read = SpeechSaved.decode(stored.toString()) as SpeechUiState.Asking
        assertEquals(SpeechSaved.MAX_HEARD, read.heard.length)
        assertEquals(SpeechSaved.MAX_CHOICES, read.choices.size)
    }

    @Test fun nothingSecretIsStored() {
        val saved = SpeechSaved.encode(SpeechUiState.Failed("Lamp", SpeechAction.ON, "ERR"))!!
        assertTrue(!saved.contains("assword"))
    }

    private val forty = VoiceValue(java.math.BigDecimal("40"), VoiceUnit.PERCENT)

    @Test fun askingWithAValueRoundTrips() {
        val a = SpeechUiState.Asking("set lamp to 40 percent", VoiceIntent.LEVEL, choices, "srv", "Home", forty)
        assertEquals(a, roundTrip(a))
        val b = SpeechUiState.Asking("set lamp to 21.5", VoiceIntent.SET, choices, null, null, VoiceValue(java.math.BigDecimal("-21.5"), VoiceUnit.NONE))
        assertEquals(b, roundTrip(b))
    }

    @Test fun aValueIntentWithoutAValueIsIdle() {
        val saved = JSONObject(SpeechSaved.encode(SpeechUiState.Asking("x", VoiceIntent.LEVEL, choices, null, null, forty))!!)
        saved.remove("val")
        saved.remove("unit")
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(saved.toString()))
        saved.put("intent", "SET")
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(saved.toString()))
    }

    @Test fun anOldAskingWithoutAValueStillDecodes() {
        val old = JSONObject(SpeechSaved.encode(SpeechUiState.Asking("turn on lamp", VoiceIntent.ON, choices, null, null))!!)
        assertTrue(!old.has("val"))
        assertEquals(SpeechUiState.Asking("turn on lamp", VoiceIntent.ON, choices, null, null), SpeechSaved.decode(old.toString()))
    }

    @Test fun rejectedRoundTrips() {
        for (p in VoiceValueProblem.values()) {
            val r = SpeechUiState.Rejected("Lamp", forty, p)
            assertEquals(r, roundTrip(r))
        }
    }

    @Test fun failedKeepsItsValue() {
        val f = SpeechUiState.Failed("Lamp", SpeechAction.ON, "no", "40 %")
        assertEquals(f, roundTrip(f))
    }

    @Test fun aHugeValueIsNotSavedAndDecodesToIdle() {
        val huge = VoiceValue(java.math.BigDecimal("1E+999999999"), VoiceUnit.NONE)
        assertNull(SpeechSaved.encode(SpeechUiState.Rejected("Lamp", huge, VoiceValueProblem.LEVEL_RANGE)))
        assertNull(SpeechSaved.encode(SpeechUiState.Asking("x", VoiceIntent.SET, choices, null, null, huge)))
        val tiny = VoiceValue(java.math.BigDecimal("1E-999999999"), VoiceUnit.NONE)
        assertNull(SpeechSaved.encode(SpeechUiState.Rejected("Lamp", tiny, VoiceValueProblem.LEVEL_RANGE)))
        assertNull(SpeechSaved.encode(SpeechUiState.Rejected("Lamp", VoiceValue(java.math.BigDecimal("1".repeat(60)), VoiceUnit.NONE), VoiceValueProblem.LEVEL_RANGE)))
    }

    @Test fun aSavedValueThatIsTooLongOrHasAHugeExponentIsIdle() {
        val saved = JSONObject(SpeechSaved.encode(SpeechUiState.Rejected("Lamp", forty, VoiceValueProblem.LEVEL_RANGE))!!)
        for (bad in listOf("1E+999999999", "1E+99999999999", "1E-999999999", "1".repeat(SpeechSaved.MAX_VALUE + 1), "1E+1000"))
            assertEquals(bad, SpeechUiState.Idle, SpeechSaved.decode(JSONObject(saved.toString()).put("val", bad).toString()))
        val asking = JSONObject(SpeechSaved.encode(SpeechUiState.Asking("x", VoiceIntent.LEVEL, choices, null, null, forty))!!)
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(asking.put("val", "1E+999999999").toString()))
    }

    @Test fun aValueAtTheLimitStillRoundTrips() {
        val v = VoiceValue(java.math.BigDecimal("1".repeat(SpeechSaved.MAX_VALUE)), VoiceUnit.NONE)
        assertEquals(SpeechUiState.Rejected("L", v, VoiceValueProblem.LEVEL_RANGE), roundTrip(SpeechUiState.Rejected("L", v, VoiceValueProblem.LEVEL_RANGE)))
    }
}
