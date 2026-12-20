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
    /** At most this many recognizer alternatives are looked at. */
    const val MAX_ALTERNATIVES = 5

    /** An alternative longer than this (after trim) is skipped, not cut. */
    const val MAX_CHARS = 120

    /** An alternative of more words than this (after folding) is skipped. */
    const val MAX_TOKENS = 12

    private class Option(val plan: VoicePlan, val score: Double)

    @JvmStatic
    fun interpret(alternatives: List<String>, grammar: VoiceGrammar, catalog: VoiceCatalog, locale: Locale): VoicePlan =
        interpret(alternatives, grammar, VoiceIndex(catalog, locale))

    /**
     * Each alternative is parsed and each parse ranked on its own (the margin is only taken within one parse). The parse
     * with the best top score wins; on a tie the earlier alternative (then the earlier parse) wins. Only the first
     * [MAX_ALTERNATIVES] are used, and an alternative over [MAX_CHARS] characters or [MAX_TOKENS] words is skipped.
     */
    @JvmStatic
    fun interpret(alternatives: List<String>, grammar: VoiceGrammar, index: VoiceIndex): VoicePlan {
        var best: Option? = null
        for (raw in alternatives.take(MAX_ALTERNATIVES)) {
            val alternative = raw.trim()
            if (alternative.isEmpty() || alternative.length > MAX_CHARS) continue
            val folded = VoiceText.fold(alternative, index.locale)
            if (VoiceText.tokens(folded).size > MAX_TOKENS) continue
            for (parse in grammar.parse(folded)) {
                val option = option(parse, grammar, index) ?: continue
                if (best == null || option.score > best.score) best = option
            }
        }
        val heard = alternatives.firstOrNull { it.isNotBlank() }.orEmpty().take(MAX_CHARS).trim()
        return best?.plan ?: VoicePlan.None(heard)
    }

    private fun option(parse: VoiceParse, grammar: VoiceGrammar, index: VoiceIndex): Option? {
        // a refused thing stays in, whatever its family, so that it is refused and not passed over
        val entries = index.entries.filter { it.candidate.refused != null || VoicePolicy.controllable(parse.intent, it.candidate.family) }
        val ranked = VoiceScore.rank(parse.nameTokens, entries, grammar.fillers)
        val top = ranked.firstOrNull()?.score ?: return null
        return when (val d = VoiceScore.decide(ranked)) {
            VoiceDecision.None -> null
            is VoiceDecision.Run -> {
                val action = if (parse.intent == VoiceIntent.ON) VoiceAction.On else VoiceAction.Off
                Option(VoicePlan.Run(listOf(VoiceStep(d.c.candidate.key, d.c.candidate.name, action))), top)
            }
            is VoiceDecision.Ask -> {
                // a refused candidate that is not the best must never be offered
                val choices = d.choices.filter { it.candidate.refused == null }
                if (choices.isEmpty()) null else Option(VoicePlan.Ask(parse.intent, choices.map { it.candidate }), top)
            }
            is VoiceDecision.Refused -> Option(VoicePlan.Refused(d.c.candidate.name, d.reason), top)
        }
    }
}
