package nl.hnogames.domoticz.speech

import java.util.Locale

sealed class VoiceAction {
    object On : VoiceAction()
    object Off : VoiceAction()
}

/** One thing to switch. */
data class VoiceStep(val key: VoiceKey, val name: String, val action: VoiceAction)

/** What a heard phrase comes to. */
sealed class VoicePlan {
    data class Run(val steps: List<VoiceStep>) : VoicePlan()
    data class Ask(val intent: VoiceIntent, val choices: List<VoiceCandidate>) : VoicePlan()
    data class Refused(val name: String, val reason: VoiceRefusal) : VoicePlan()
    data class None(val heard: String) : VoicePlan()
}

/** Pure: from the recognizer's alternatives and the catalog of a server to a plan. Nothing is sent from here. */
object VoiceInterpreter {
    private class Option(val plan: VoicePlan, val score: Double)

    /**
     * Each alternative is parsed and each parse ranked on its own (the margin is only taken within one parse). The parse
     * with the best top score wins; on a tie the earlier alternative (then the earlier parse) wins.
     */
    @JvmStatic
    fun interpret(alternatives: List<String>, grammar: VoiceGrammar, catalog: VoiceCatalog, locale: Locale): VoicePlan {
        val heard = alternatives.map { it.trim() }.filter { it.isNotEmpty() }
        var best: Option? = null
        for (alternative in heard) {
            val folded = VoiceText.fold(alternative, locale)
            for (parse in grammar.parse(folded)) {
                val option = option(parse, grammar, catalog, locale) ?: continue
                if (best == null || option.score > best.score) best = option
            }
        }
        return best?.plan ?: VoicePlan.None(heard.firstOrNull().orEmpty())
    }

    private fun option(parse: VoiceParse, grammar: VoiceGrammar, catalog: VoiceCatalog, locale: Locale): Option? {
        // a refused thing stays in, whatever its family, so that it is refused and not passed over
        val candidates = catalog.candidates.filter { it.refused != null || VoicePolicy.controllable(parse.intent, it.family) }
        val ranked = VoiceScore.rank(parse.nameTokens, candidates, locale, grammar.fillers)
        val top = ranked.firstOrNull()?.score ?: return null
        return when (val d = VoiceScore.decide(ranked)) {
            VoiceDecision.None -> null
            is VoiceDecision.Run -> {
                val action = if (parse.intent == VoiceIntent.ON) VoiceAction.On else VoiceAction.Off
                Option(VoicePlan.Run(listOf(VoiceStep(d.c.candidate.key, d.c.candidate.name, action))), top)
            }
            is VoiceDecision.Ask -> Option(VoicePlan.Ask(parse.intent, d.choices.map { it.candidate }), top)
            is VoiceDecision.Refused -> Option(VoicePlan.Refused(d.c.candidate.name, d.reason), top)
        }
    }
}
