package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.FakeRoutinePrefs
import nl.hnogames.domoticz.routines.engine.Observed
import nl.hnogames.domoticz.routines.engine.RoutineFixtures.routine
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.routines.engine.RoutineStarter
import nl.hnogames.domoticz.routines.engine.StartDecision
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class SpeechPhraseKeyTest {
    private val store = RoutineStore(FakeRoutinePrefs())

    private fun save(source: String) = store.save(
        routine("r1").copy(triggers = listOf(RoutineStarter(StarterKind.SPEECH, source, StarterEvent.FIRE))),
    )

    /** The routines a stored phrase starts when it is sent under [locale]. */
    private fun say(stored: String, locale: Locale = Locale.ENGLISH): List<String> {
        val normalize = SpeechMatcher("", "", locale)::normalize
        val key = SpeechPhraseKey.of(stored, normalize) { store.usedSources(StarterKind.SPEECH) }.orEmpty()
        return StartDecision.of(store, Observed.Speech(key), StarterEvent.FIRE, normalize).hits.map { it.routineId }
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
