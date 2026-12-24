package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.FakeRoutinePrefs
import nl.hnogames.domoticz.triggers.routine.Observed
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import nl.hnogames.domoticz.triggers.routine.StartDecision
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class SpeechClaimKeyTest {
    private val store = RoutineStore(FakeRoutinePrefs(), claimFree = true)

    private fun save(source: String) = store.save(
        routine("r1").copy(triggers = listOf(RoutineTrigger(TriggerKind.SPEECH, source, TriggerEvent.FIRE))),
    )

    /** The routines a stored phrase starts when it is sent under [locale]. */
    private fun say(stored: String, locale: Locale = Locale.ENGLISH): List<String> {
        val normalize = SpeechMatcher("", "", locale)::normalize
        val key = SpeechClaimKey.of(stored, normalize) { store.usedSources(TriggerKind.SPEECH) }.orEmpty()
        return StartDecision.of(store, Observed.Speech(key), TriggerEvent.FIRE, normalize).hits.map { it.routineId }
    }

    @Test
    fun aPhraseStoredWithCapitalsStartsItsRoutine() {
        save("turn on lamp")
        assertEquals(listOf("r1"), say("Turn  on lamp."))
    }

    @Test
    fun aRoutineMadeInTurkishStartsUnderEnglish() {
        // Turkish lower cases "I" to a dotless i
        save(SpeechMatcher("", "", Locale("tr")).normalize("LIGHTS"))
        assertEquals(listOf("r1"), say("LIGHTS"))
    }

    @Test
    fun aRoutineMadeInEnglishStartsUnderTurkish() {
        save("lights")
        assertEquals(listOf("r1"), say("LIGHTS", Locale("tr")))
    }
}
