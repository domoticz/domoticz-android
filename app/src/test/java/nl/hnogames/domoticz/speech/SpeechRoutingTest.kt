package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SpeechRoutingTest {
    private val questions = VoiceAskStrings.questions()
    private val matcher = SpeechMatcher("On", "Off", Locale.ENGLISH)

    private fun saved(phrase: String) = SpeechInfo().apply {
        id = phrase
        name = phrase
        isEnabled = true
    }

    private fun route(said: List<String>, templates: Boolean, vararg phrases: SpeechInfo) =
        SpeechRouting.route(said, matcher.match(said, phrases.toList()), questions, templates, matcher::normalize)

    private fun sends(route: SpeechRoute) =
        route is SpeechRoute.Interpret || (route is SpeechRoute.Heard && route.match is SpeechMatch.Matched)

    @Test fun aQuestionNeverYieldsASend() {
        val phrases = arrayOf(saved("is the kitchen light"), saved("kitchen light"), saved("lamp"))
        val asked = listOf(
            listOf("is the kitchen light on"), listOf("is the kitchen light off"), listOf("kitchen light on?"),
            listOf("how warm is the living room"), listOf("how much power are we using"), listOf("is it cold"),
            listOf("turn on the lamp?"), listOf("is the lamp on", "lamp on"),
        )
        for (said in asked) for (templates in listOf(true, false)) {
            val route = route(said, templates, *phrases)
            assertTrue("$said $templates $route", !sends(route))
        }
    }

    @Test fun commandsStillRun() {
        assertTrue(sends(route(listOf("kitchen light on"), false, saved("kitchen light"))))
        assertTrue(route(listOf("turn on the kitchen light"), true) is SpeechRoute.Interpret)
        assertEquals(
            SpeechRoute.Heard(SpeechMatch.NotFound("movie time", emptyList())), route(listOf("movie time"), false),
        )
        // the very words the user saved run, although they read like a question
        assertTrue(sends(route(listOf("is the kitchen light on"), true, saved("is the kitchen light on"))))
    }
}
