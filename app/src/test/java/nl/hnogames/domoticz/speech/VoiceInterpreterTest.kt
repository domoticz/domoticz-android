package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceInterpreterTest {
    private val en = Locale.ENGLISH
    private val grammar = VoiceGrammar(
        mapOf(
            VoiceIntent.ON to listOf("turn on {name}", "turn {name} on"),
            VoiceIntent.OFF to listOf("turn off {name}", "turn {name} off"),
        ),
        setOf("the", "please"), "on", "off", en,
    )

    private fun cand(
        idx: Int, name: String, family: DeviceFamily = DeviceFamily.TOGGLE,
        kind: VoiceTargetKind = VoiceTargetKind.DEVICE, refused: VoiceRefusal? = null,
    ) = VoiceCandidate(VoiceKey(kind, idx), name, family, refused, null)

    private fun plan(vararg heard: String, candidates: List<VoiceCandidate>) =
        VoiceInterpreter.interpret(heard.toList(), grammar, VoiceCatalog(null, candidates, 0L), en)

    private fun step(p: VoicePlan) = (p as VoicePlan.Run).steps.single()

    @Test fun onAndOffRun() {
        val c = listOf(cand(1, "Kitchen light"), cand(2, "Hall"))
        assertEquals(VoiceAction.On, step(plan("turn on the kitchen light", candidates = c)).action)
        assertEquals(1, step(plan("turn on the kitchen light", candidates = c)).key.idx)
        assertEquals(VoiceAction.Off, step(plan("kitchen light off", candidates = c)).action)
        assertEquals(VoiceAction.On, step(plan("turn kitchen light on", candidates = c)).action)
    }

    @Test fun sensorNotControllable() {
        val c = listOf(cand(1, "Temperature", DeviceFamily.SENSOR))
        assertTrue(plan("turn on temperature", candidates = c) is VoicePlan.None)
    }

    @Test fun sceneOffNotOffered() {
        val c = listOf(cand(1, "Movie", DeviceFamily.SCENE, VoiceTargetKind.SCENE))
        assertTrue(plan("turn off movie", candidates = c) is VoicePlan.None)
        assertEquals(VoiceKey(VoiceTargetKind.SCENE, 1), step(plan("turn on movie", candidates = c)).key)
    }

    @Test fun lockRefusedEvenIfSecondBestOk() {
        val c = listOf(cand(1, "Front door", refused = VoiceRefusal.LOCK), cand(2, "Front door light"))
        assertEquals(VoicePlan.Refused("Front door", VoiceRefusal.LOCK), plan("turn on front door", candidates = c))
    }

    @Test fun lockRefusedAlsoWhenItsFamilyIsNotControllable() {
        val c = listOf(cand(1, "Alarm", DeviceFamily.SECURITY, refused = VoiceRefusal.LOCK))
        assertEquals(VoicePlan.Refused("Alarm", VoiceRefusal.LOCK), plan("turn off alarm", candidates = c))
    }

    @Test fun protectedRefused() {
        val c = listOf(cand(1, "Garage", refused = VoiceRefusal.PROTECTED))
        assertEquals(VoicePlan.Refused("Garage", VoiceRefusal.PROTECTED), plan("turn on garage", candidates = c))
        val d = DeviceFixtures.device()
        assertEquals(
            VoiceRefusal.PROTECTED,
            VoicePolicy.refusal(d.switchTypeVal, d.switchType, d.type, d.subType, true)
        )
        assertNull(VoicePolicy.refusal(d.switchTypeVal, d.switchType, d.type, d.subType, false))
        val lock = DeviceFixtures.device(switchTypeVal = 19)
        assertEquals(
            VoiceRefusal.LOCK,
            VoicePolicy.refusal(lock.switchTypeVal, lock.switchType, lock.type, lock.subType, true)
        )
    }

    @Test fun bestAlternativeChosen() {
        val c = listOf(cand(1, "Kitchen light"), cand(2, "Hall"))
        // the first alternative is a poor hearing; the second is exact
        val p = plan("turn on kitchen lite", "turn on kitchen light", candidates = c)
        assertEquals(1, step(p).key.idx)
        assertTrue(plan("turn on hall", "turn on kitchen light", candidates = c).let { step(it).key.idx == 2 })
    }

    @Test fun tieKeepsTheEarlierAlternative() {
        val c = listOf(cand(1, "Kitchen"), cand(2, "Hall"))
        assertEquals(2, step(plan("turn on hall", "turn on kitchen", candidates = c)).key.idx)
    }

    @Test fun closeNamesAsk() {
        val c = listOf(cand(1, "Lamp left"), cand(2, "Lamp lift"), cand(3, "Hall"))
        val p = plan("turn on lamp lft", candidates = c)
        assertTrue(p is VoicePlan.Ask)
    }

    @Test fun lamp2NameNotSplitOddly() {
        val c = listOf(cand(1, "Lamp"), cand(2, "Lamp 2"))
        assertEquals(2, step(plan("turn on lamp 2", candidates = c)).key.idx)
        assertEquals(2, step(plan("lamp 2 off", candidates = c)).key.idx)
        assertEquals(1, step(plan("lamp off", candidates = c)).key.idx)
    }

    @Test fun nothingHeardIsNone() {
        assertEquals(VoicePlan.None("what time is it"), plan("what time is it", candidates = listOf(cand(1, "Lamp"))))
        assertEquals(VoicePlan.None(""), plan(candidates = emptyList()))
    }

    @Test fun anAlternativeOver120CharsIsSkippedAndAShorterOneStillRuns() {
        val c = listOf(cand(1, "Lamp"))
        val long = "turn on lamp " + "x".repeat(108)
        assertEquals(121, long.length)
        assertEquals(VoicePlan.None(long.take(120)), plan(long, candidates = c))
        assertEquals(1, step(plan(long, "turn on lamp", candidates = c)).key.idx)
    }

    @Test fun anAlternativeOf13WordsIsSkippedAndAShorterOneStillRuns() {
        val c = listOf(cand(1, "Lamp"))
        val words13 = "turn on lamp " + (1..10).joinToString(" ") { "w" }
        assertEquals(13, words13.split(' ').size)
        assertTrue(plan(words13, candidates = c) is VoicePlan.None)
        assertEquals(1, step(plan(words13, "turn on lamp", candidates = c)).key.idx)
    }

    @Test fun onlyTheFirstFiveAlternativesAreUsed() {
        val c = listOf(cand(1, "Lamp"))
        val junk = Array(5) { "nothing here $it" }
        assertTrue(plan(*junk, "turn on lamp", candidates = c) is VoicePlan.None)
        assertEquals(1, step(plan(*junk.copyOfRange(0, 4), "turn on lamp", candidates = c)).key.idx)
    }

    @Test fun anAskNeverOffersARefusedCandidate() {
        val c = listOf(
            cand(1, "Hall light"), cand(2, "Hall lights"), cand(3, "Hall lamp", refused = VoiceRefusal.PROTECTED),
        )
        var asks = 0
        for (heard in listOf("turn on hall light", "turn on hall lamps", "turn on hall")) {
            val p = plan(heard, candidates = c)
            if (p is VoicePlan.Ask) {
                asks++
                assertTrue(heard, p.choices.none { it.refused != null })
            }
        }
        assertTrue("at least one case must be an Ask", asks > 0)
    }

    @Test fun differentNumbersNeverRun() {
        val c = listOf(cand(1, "Lamp 1"))
        val p = plan("turn on lamp 2", candidates = c)
        assertTrue(p.toString(), p is VoicePlan.Ask)
        assertEquals(1, (p as VoicePlan.Ask).choices.single().key.idx)
    }
}
