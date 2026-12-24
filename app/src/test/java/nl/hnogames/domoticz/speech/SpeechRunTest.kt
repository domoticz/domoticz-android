package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.DispatchDecision
import nl.hnogames.domoticz.triggers.routine.FakeRoutinePrefs
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import nl.hnogames.domoticz.ui.triggers.TriggerAccess
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class SpeechRunTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)

    private fun claim(source: String) = store.save(
        routine("r1").copy(triggers = listOf(RoutineTrigger(TriggerKind.SPEECH, source, TriggerEvent.FIRE))),
    )

    /** As the sheet sends a stored phrase, under [locale]: what happened. */
    private fun say(stored: String, locale: Locale = Locale.ENGLISH): List<String> {
        val info = SpeechInfo().apply { id = stored }
        val key = TriggerAccess.speech(SpeechMatcher("", "", locale)::normalize) {
            store.usedSources(TriggerKind.SPEECH)
        }.runId(info)
        val did = ArrayList<String>()
        SpeechRun.send(
            dispatch = { DispatchDecision.of(store, TriggerKind.SPEECH, key, TriggerEvent.FIRE) },
            ownMayFire = { it.ownMayFire },
            follow = { did.add("follow " + it.routineIds) },
            own = { did.add("own") },
        )
        return did
    }

    @Test
    fun aFreePhraseDoesItsOwnAction() {
        assertEquals(listOf("own"), say("Turn on lamp"))
    }

    @Test
    fun aClaimedPhraseStoredWithCapitalsNeverDoesItsOwnAction() {
        claim("turn on lamp")
        assertEquals(listOf("follow [r1]"), say("Turn  on lamp."))
    }

    @Test
    fun aClaimSurvivesALanguageChangeBothWays() {
        // Turkish lower cases "I" to a dotless i
        claim(SpeechMatcher("", "", Locale("tr")).normalize("LIGHTS"))
        assertEquals(listOf("follow [r1]"), say("LIGHTS"))
    }

    @Test
    fun aClaimMadeInEnglishHoldsUnderTurkish() {
        claim("lights")
        assertEquals(listOf("follow [r1]"), say("LIGHTS", Locale("tr")))
    }

    @Test
    fun unknownClaimsNeverDoTheOwnAction() {
        prefs.map[RoutineStore.KEY] = "{broken"
        prefs.map[RoutineStore.CLAIMS_KEY] = "{broken"
        assertEquals(listOf("follow []"), say("Turn on lamp"))
    }
}
