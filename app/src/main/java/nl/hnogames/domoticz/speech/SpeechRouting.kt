package nl.hnogames.domoticz.speech

/** Where what was heard goes. Of these only [Heard] with a match, and [Interpret], can lead to a send. */
sealed class SpeechRoute {
    /** A question that can be answered: it is read, never sent. */
    data class Ask(val asked: VoiceAsked) : SpeechRoute()

    /** No saved phrase took it: the built-in commands read it. */
    data class Interpret(val matches: List<String>, val match: SpeechMatch.NotFound) : SpeechRoute()

    /** What the saved phrases made of it; also a question that cannot be answered, as not found. */
    data class Heard(val match: SpeechMatch) : SpeechRoute()
}

object SpeechRouting {
    /**
     * Question or command. [templates] is whether the built-in commands and questions are on; [match] is what the saved
     * phrases made of [matches].
     */
    fun route(
        matches: List<String>?, match: SpeechMatch, questions: VoiceQuestions, templates: Boolean,
        normalize: (String?) -> String,
    ): SpeechRoute {
        // a question is recognised before anything can be sent
        val asked = matches?.let { questions.read(it) }
        if (matches != null && asked != null && !questions.savedPhraseWins(match, matches, normalize)) {
            return if (templates && asked.parses.isNotEmpty()) SpeechRoute.Ask(asked)
            else SpeechRoute.Heard(SpeechMatch.NotFound(asked.heard, emptyList()))
        }
        // a saved phrase always wins; the built-in commands only read what no saved phrase took
        if (match is SpeechMatch.NotFound && !matches.isNullOrEmpty() && templates) return SpeechRoute.Interpret(matches, match)
        return SpeechRoute.Heard(match)
    }
}
