package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import java.util.Locale

sealed class VoiceAction {
    object On : VoiceAction()
    object Off : VoiceAction()

    /** A level (percent of the device's scale) or a setpoint; [intent] is LEVEL or SETPOINT, or SET when only the device fetched can settle which (see [VoicePolicy.valueIntent]). */
    data class Value(val intent: VoiceIntent, val value: VoiceValue) : VoiceAction()
}

/** One thing to switch. */
data class VoiceStep(val key: VoiceKey, val name: String, val action: VoiceAction)

/** What a heard phrase comes to. */
sealed class VoicePlan {
    data class Run(val steps: List<VoiceStep>) : VoicePlan()
    data class Ask(
        val intent: VoiceIntent, val choices: List<VoiceCandidate>, val value: VoiceValue? = null,
        val rooms: List<VoiceRoomChoice> = emptyList(),
    ) : VoicePlan()

    /** A room was named: what switching it [on] or off comes to. */
    data class Room(val result: VoiceRoomPlan, val on: Boolean) : VoicePlan()

    /** The best thing is named, but it cannot take the [value] heard; nothing is sent, and no other candidate is tried. */
    data class Rejected(val name: String, val value: VoiceValue, val problem: VoiceValueProblem) : VoicePlan()
    data class Refused(val name: String, val reason: VoiceRefusal) : VoicePlan()
    data class None(val heard: String) : VoicePlan()

    /** Several commands in one sentence, each of them clear; [skipped] are the room members left out. */
    data class Several(val lines: List<VoicePartLine>, val steps: List<VoiceMultiStep>, val skipped: Int) : VoicePlan()

    /** Several commands of which [part] cannot be run: none of them is. */
    data class NotAll(val part: String, val problem: VoiceSplitProblem) : VoicePlan()
}

/** Pure: from the recognizer's alternatives and the catalog of a server to a plan. Nothing is sent from here. */
object VoiceInterpreter {
    /** At most this many recognizer alternatives are parsed. */
    const val MAX_ALTERNATIVES = 5

    /** An alternative longer than this (after trim) is skipped, not cut. */
    const val MAX_CHARS = 120

    /** An alternative of more words than this (after folding) is skipped. */
    const val MAX_TOKENS = 12

    /**
     * At most this many characters (plus one for each alternative) are searched for doubt about a number, over all
     * alternatives. When there is more, no value runs.
     */
    const val MAX_DOUBT_CHARS = 4000

    private class Option(val plan: VoicePlan, val score: Double, val room: Boolean = false) {
        /** A better score wins; on a tie a device is preferred to a room. */
        fun beats(other: Option): Boolean = score > other.score || (score == other.score && other.room && !room)
    }

    @JvmStatic
    fun interpret(alternatives: List<String>, grammar: VoiceGrammar, catalog: VoiceCatalog, locale: Locale): VoicePlan =
        interpret(alternatives, grammar, VoiceIndex(catalog, locale))

    /**
     * Each alternative is parsed and each parse ranked on its own (the margin is only taken within one parse). The parse
     * with the best top score wins; on a tie the earlier alternative (then the earlier parse) wins. Only the first
     * [MAX_ALTERNATIVES] are parsed, and an alternative over [MAX_CHARS] characters or [MAX_TOKENS] words is skipped.
     * The checks for doubt below cover all alternatives; past [MAX_DOUBT_CHARS] they are not made and no value runs.
     *
     * A sign that may have been lost in any of the alternatives ([VoiceGrammar.signLost]: "- 18", "-.5", "to -eighteen")
     * blocks the value templates for all of them, as another alternative may be the same words without the sign and would
     * read as a positive number. Coarse on purpose: ON and OFF still run. A number that starts with its decimal mark
     * ([VoiceText.leadingMark]: ".5") blocks them in the same way.
     *
     * The same holds for a sign heard as a word ([VoiceGrammar.hasMinusWord]) or a negative number: when any considered
     * alternative has one and any alternative parses a positive number ("set freezer to 18" next to "set freezer to minus
     * 18"), the sign is in doubt and no value runs, in either order. Alternatives that all agree on a negative number
     * still run it. An alternative that is not parsed (past [MAX_ALTERNATIVES], or skipped for its length) still counts
     * with a minus word or a negative number token in it.
     */
    @JvmStatic
    fun interpret(alternatives: List<String>, grammar: VoiceGrammar, index: VoiceIndex): VoicePlan {
        var best: Option? = null
        val rooms = VoiceRoomIndex(index.catalog, index)
        var size = 0L
        val tooMuch = alternatives.any {
            size += it.length + 1
            size > MAX_DOUBT_CHARS
        }
        val scanned = if (tooMuch) alternatives.take(MAX_ALTERNATIVES) else alternatives
        val folds = ArrayList<String>()
        val skipped = ArrayList<String>()
        for ((i, raw) in scanned.withIndex()) {
            val alternative = raw.trim()
            if (alternative.isEmpty()) continue
            val folded = VoiceText.fold(alternative, index.locale)
            val unparsed = i >= MAX_ALTERNATIVES || alternative.length > MAX_CHARS || VoiceText.tokens(folded).size > MAX_TOKENS
            if (unparsed) skipped.add(folded) else folds.add(folded)
        }
        val numbers = folds.flatMap { f -> grammar.parse(f).mapNotNull { it.value?.number } }
        // fold keeps a "-" at the start of a word only for a negative number
        val signInDoubt = folds.any { grammar.hasMinusWord(it) } || numbers.any { it.signum() < 0 } ||
            skipped.any { f -> grammar.hasMinusWord(f) || VoiceText.tokens(f).any { it.startsWith("-") } }
        val signLost = tooMuch || scanned.any { grammar.signLost(it.trim()) || VoiceText.leadingMark(it.trim()) } ||
            (signInDoubt && numbers.any { it.signum() > 0 })
        for (folded in folds) {
            for (parse in grammar.parse(folded, signLost)) {
                val option = withRooms(option(parse, grammar, index), parse, grammar, index, rooms) ?: continue
                if (best == null || option.beats(best)) best = option
            }
        }
        val heard = alternatives.firstOrNull { it.isNotBlank() }.orEmpty().take(MAX_CHARS).trim()
        return best?.plan ?: VoicePlan.None(heard)
    }

    /** [device] as it is, or what the rooms that the same words may mean make of it (see [VoiceRoomMatch]). */
    private fun withRooms(device: Option?, parse: VoiceParse, grammar: VoiceGrammar, index: VoiceIndex, rooms: VoiceRoomIndex): Option? {
        val matches = rooms.match(parse.nameTokens, grammar)
        val on = parse.intent == VoiceIntent.ON
        val switching = parse.value == null && (on || parse.intent == VoiceIntent.OFF)
        // a room without anything to switch does not take the place of a device
        val usable = if (device == null || !switching) matches else matches.filter {
            VoiceRooms.plan(index.catalog, it.choice.room, it.choice.scope, on) !is VoiceRoomPlan.Empty
        }
        val decision = VoiceRoomMatch.decide(usable, device?.score)
        if (decision == VoiceRoomDecision.Device) return device
        val score = maxOf(usable.first().score, device?.score ?: 0.0)
        // a device that is refused or cannot take the value says so, rather than be passed over
        val devicePlan = device?.plan
        if (decision is VoiceRoomDecision.Ask && decision.withDevices &&
            (devicePlan is VoicePlan.Refused || devicePlan is VoicePlan.Rejected)
        ) return device
        val devices = if (decision !is VoiceRoomDecision.Ask || !decision.withDevices) emptyList() else when (devicePlan) {
            is VoicePlan.Ask -> devicePlan.choices
            is VoicePlan.Run -> devicePlan.steps.mapNotNull { step -> index.catalog.candidates.firstOrNull { it.key == step.key } }
            else -> emptyList()
        }.take(VoiceRoomMatch.MAX_CHOICES - 1)
        if (!switching) {
            // a value fits no room: a device heard just as well is asked about, else one that can take it gets it,
            // else the room is told why not
            if (devices.isNotEmpty()) return Option(VoicePlan.Ask(parse.intent, devices, parse.value), score)
            if (devicePlan is VoicePlan.Run || devicePlan is VoicePlan.Ask) return Option(devicePlan, score)
            val name = usable.first().choice.room.name
            return Option(VoicePlan.Room(VoiceRoomPlan.NoValue(name), on), score, room = true)
        }
        return when (decision) {
            is VoiceRoomDecision.Run -> {
                // a scene of exactly this name cannot be switched off and may be what was meant: the room is not switched unasked
                if (!on && sceneCalled(parse.nameTokens, grammar, index)) {
                    return Option(VoicePlan.Ask(parse.intent, emptyList(), rooms = listOf(decision.choice)), score, room = true)
                }
                val result = VoiceRooms.plan(index.catalog, decision.choice.room, decision.choice.scope, on)
                Option(VoicePlan.Room(result, on), score, room = true)
            }
            is VoiceRoomDecision.Ask -> {
                val offered = decision.rooms.take(VoiceRoomMatch.MAX_CHOICES - devices.size)
                Option(VoicePlan.Ask(parse.intent, devices, rooms = offered), score, room = devices.isEmpty())
            }
            VoiceRoomDecision.Device -> device
        }
    }

    private fun sceneCalled(nameTokens: List<String>, grammar: VoiceGrammar, index: VoiceIndex): Boolean {
        val scenes = index.entries.filter { it.candidate.key.kind == VoiceTargetKind.SCENE }
        return VoiceScore.rank(nameTokens, scenes, grammar.fillers).firstOrNull()?.let { it.score >= 1.0 } == true
    }

    private fun option(parse: VoiceParse, grammar: VoiceGrammar, index: VoiceIndex): Option? {
        // a refused thing stays in, whatever its family, so that it is refused and not passed over
        val entries = index.entries.filter { it.candidate.refused != null || VoicePolicy.controllable(parse.intent, it.candidate.family) }
        val ranked = VoiceScore.rank(parse.nameTokens, entries, grammar.fillers)
        val top = ranked.firstOrNull()?.score ?: return null
        val value = parse.value
        return when (val d = VoiceScore.decide(ranked)) {
            VoiceDecision.None -> null
            is VoiceDecision.Run -> {
                val family = d.c.candidate.family
                val action: VoiceAction = when {
                    value != null -> {
                        val intent = VoicePolicy.valueIntent(parse.intent, family)
                        val problem = if (intent == null) VoiceValueProblem.NOT_SETTABLE else problem(intent, value)
                        if (problem != null) return Option(VoicePlan.Rejected(d.c.candidate.name, value, problem), top)
                        VoiceAction.Value(intent!!, value)
                    }
                    parse.intent == VoiceIntent.ON -> VoiceAction.On
                    else -> VoiceAction.Off
                }
                Option(VoicePlan.Run(listOf(VoiceStep(d.c.candidate.key, d.c.candidate.name, action))), top)
            }
            is VoiceDecision.Ask -> {
                // a refused candidate that is not the best must never be offered
                var choices = d.choices.filter { it.candidate.refused == null }
                if (choices.isEmpty()) return null
                if (value != null) {
                    // only what takes this value is offered; when nothing does, the best one is told why not
                    val fits = choices.filter { problemOf(parse.intent, it.candidate.family, value) == null }
                    if (fits.isEmpty()) {
                        val first = choices.first().candidate
                        val problem = problemOf(parse.intent, first.family, value) ?: VoiceValueProblem.NOT_SETTABLE
                        return Option(VoicePlan.Rejected(first.name, value, problem), top)
                    }
                    choices = fits
                }
                Option(VoicePlan.Ask(parse.intent, choices.map { it.candidate }, value), top)
            }
            is VoiceDecision.Refused -> Option(VoicePlan.Refused(d.c.candidate.name, d.reason), top)
        }
    }

    /** Why a thing of [family] cannot take [value] as [intent]; null when it can. A setpoint is checked against the device when it is sent. */
    private fun problemOf(intent: VoiceIntent, family: DeviceFamily, value: VoiceValue): VoiceValueProblem? {
        val resolved = VoicePolicy.valueIntent(intent, family) ?: return VoiceValueProblem.NOT_SETTABLE
        return problem(resolved, value)
    }

    private fun problem(intent: VoiceIntent, value: VoiceValue): VoiceValueProblem? =
        if (intent == VoiceIntent.LEVEL) VoiceValues.level(value.number) else null
}
