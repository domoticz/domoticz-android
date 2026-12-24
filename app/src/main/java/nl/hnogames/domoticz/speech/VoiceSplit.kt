package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo

/** One send of a sentence with several commands; a member of a room part keeps the room, to be checked against it. */
data class VoiceMultiStep(val step: VoiceStep, val roomIdx: Int? = null, val scope: VoiceRoomScope? = null)

/** What the sheet shows of one part before it is run; [count] is the devices of a room part. */
data class VoicePartLine(val name: String, val action: VoiceAction, val room: Boolean = false, val count: Int = 0)

/** Why a sentence with several commands is not run at all. */
enum class VoiceSplitProblem { UNCLEAR, QUESTION, EVERYTHING, PHRASE, LOCK, PROTECTED, CONFLICT, TOO_MANY_PARTS, TOO_MANY, NUMBER }

/**
 * Pure: reads a sentence as several commands joined by an "and" word. Either every part is a clear, allowed command or
 * nothing is run. Nothing is sent from here.
 *
 * A part without a verb takes the one of the part before it, only when that one stands in front of the name
 * ("turn on kitchen and hall"). A saved phrase can be a part when it says on or off and nothing else is needed to run it.
 */
class VoiceSplit(
    private val grammar: VoiceGrammar,
    private val index: VoiceIndex,
    andWords: String,
    private val matcher: SpeechMatcher,
    private val commands: List<SpeechInfo>,
    /** The phrases routines use; null when they could not be read, and then no saved phrase can be a part. */
    claimed: Set<String>?,
    private val isQuestion: (String) -> Boolean,
) {
    private val ands = andWords.split('|').map { VoiceText.fold(it, index.locale) }.filter { it.isNotEmpty() }.toSet()
    private val claimed = claimed?.map(matcher::normalize)?.toSet()

    /**
     * [whole] is what the sentence reads as in one piece. It stays when it switches something, or names something with an
     * "and" in its name; else the parts are read, from the first alternative.
     */
    fun plan(alternatives: List<String>, whole: VoicePlan): VoicePlan {
        if (whole is VoicePlan.Run || whole is VoicePlan.Room || names(whole).any(::hasAnd)) return whole
        val heard = alternatives.firstOrNull { it.isNotBlank() }?.trim() ?: return whole
        // a routine's phrase with an "and" in it is not taken apart
        if (heard.length > MAX_CHARS || matcher.normalize(heard) in claimed.orEmpty()) return whole
        val parts = split(VoiceText.fold(heard, index.locale))
        if (parts.size < 2) return whole
        // only a sentence that starts as a command is taken apart
        val first = parts.first()
        if (grammar.parse(first).isEmpty() && saved(first) == null) return whole
        if (parts.size > MAX_PARTS) return VoicePlan.NotAll(heard, VoiceSplitProblem.TOO_MANY_PARTS)

        val lines = ArrayList<VoicePartLine>()
        val steps = LinkedHashMap<VoiceKey, VoiceMultiStep>()
        var skipped = 0
        var verb: VoiceParse? = null
        for (part in parts) {
            val read = read(part, verb)
            if (read is Part.No) return VoicePlan.NotAll(part, read.problem)
            read as Part.Yes
            verb = read.verb
            for (step in read.steps) {
                val old = steps[step.step.key]
                if (old == null) steps[step.step.key] = step
                else if (old.step.action != step.step.action) return VoicePlan.NotAll(part, VoiceSplitProblem.CONFLICT)
            }
            lines.add(read.line)
            skipped += read.skipped
        }
        if (steps.size > VoiceRooms.MAX_STEPS) return VoicePlan.NotAll(heard, VoiceSplitProblem.TOO_MANY)
        if (steps.values.any { it.step.action is VoiceAction.Value } && numberInDoubt(alternatives))
            return VoicePlan.NotAll(heard, VoiceSplitProblem.NUMBER)
        return VoicePlan.Several(lines, steps.values.toList(), skipped)
    }

    /** The folded phrase cut at the "and" words, except inside a number ("twenty and a half"). */
    fun split(folded: String): List<String> {
        val parts = ArrayList<List<String>>()
        var part = ArrayList<String>()
        val tokens = VoiceText.tokens(folded)
        for ((i, token) in tokens.withIndex()) {
            val next = tokens.drop(i + 1).firstOrNull { it !in grammar.fillers }
            if (token in ands && !(part.lastOrNull()?.let(grammar::isNumber) == true && next?.let(grammar::isNumber) == true)) {
                parts.add(part)
                part = ArrayList()
            } else part.add(token)
        }
        parts.add(part)
        return parts.filter { it.isNotEmpty() }.map { it.joinToString(" ") }
    }

    private sealed class Part {
        class Yes(val steps: List<VoiceMultiStep>, val line: VoicePartLine, val verb: VoiceParse?, val skipped: Int = 0) : Part()
        class No(val problem: VoiceSplitProblem) : Part()
    }

    private fun read(part: String, verb: VoiceParse?): Part {
        if (isQuestion(part)) return Part.No(VoiceSplitProblem.QUESTION)
        saved(part)?.let { return phrase(it) }
        var text = part
        if (grammar.parse(part).isEmpty()) {
            // the verb of the part before, when it stands in front of the name
            val pattern = verb?.pattern?.takeIf { it.endsWith("{name}") } ?: return Part.No(VoiceSplitProblem.UNCLEAR)
            text = pattern.replace("{name}", part)
        }
        val own = grammar.parse(VoiceText.fold(text, index.locale)).firstOrNull()?.takeIf { it.value == null }
        return when (val plan = VoiceInterpreter.interpret(listOf(text), grammar, index)) {
            is VoicePlan.Run -> {
                val step = plan.steps.singleOrNull() ?: return Part.No(VoiceSplitProblem.UNCLEAR)
                Part.Yes(listOf(VoiceMultiStep(step)), VoicePartLine(step.name, step.action), own)
            }
            is VoicePlan.Room -> room(plan, own)
            is VoicePlan.Refused -> Part.No(refusal(plan.reason))
            is VoicePlan.Ask -> Part.No(
                if (plan.rooms.any { it.scope == VoiceRoomScope.ALL }) VoiceSplitProblem.EVERYTHING else VoiceSplitProblem.UNCLEAR
            )
            else -> Part.No(VoiceSplitProblem.UNCLEAR)
        }
    }

    private fun room(plan: VoicePlan.Room, verb: VoiceParse?): Part = when (val r = plan.result) {
        is VoiceRoomPlan.Ready ->
            if (r.scope == VoiceRoomScope.ALL) Part.No(VoiceSplitProblem.EVERYTHING)
            else {
                val action = if (plan.on) VoiceAction.On else VoiceAction.Off
                Part.Yes(
                    r.steps.map { VoiceMultiStep(it, r.room.idx, r.scope) },
                    VoicePartLine(r.room.name, action, room = true, count = r.steps.size), verb, r.skipped,
                )
            }
        is VoiceRoomPlan.Refused -> Part.No(refusal(r.reason))
        is VoiceRoomPlan.TooMany -> Part.No(VoiceSplitProblem.TOO_MANY)
        else -> Part.No(VoiceSplitProblem.UNCLEAR)
    }

    /** What a part that is a saved phrase or a routine's comes to; null when it is neither. */
    private fun saved(part: String): SpeechMatch? {
        val match = matcher.match(listOf(part), commands)
        if (match !is SpeechMatch.NotFound) return match
        val said = matcher.normalize(part)
        val held = claimed.orEmpty()
        return if (said in held || said.substringBeforeLast(' ') in held) SpeechMatch.Disabled(SpeechInfo(), said) else null
    }

    private fun phrase(match: SpeechMatch): Part {
        val no = Part.No(VoiceSplitProblem.PHRASE)
        if (match !is SpeechMatch.Matched || match.action == SpeechAction.TOGGLE) return no
        val info = match.info
        val held = claimed ?: return no
        if (matcher.normalize(info.id) in held || match.heard in held) return no
        if (!info.value.isNullOrEmpty() || !info.switchPassword.isNullOrEmpty()) return no
        if (info.serverId != null && info.serverId != index.catalog.serverId) return no
        val target = index.catalog.candidates.firstOrNull {
            it.key.idx == info.switchIdx &&
                (it.key.kind == VoiceTargetKind.SCENE || it.key.kind == VoiceTargetKind.GROUP) == info.isSceneOrGroup &&
                it.key.kind != VoiceTargetKind.ROOM
        } ?: return no
        target.refused?.let { return Part.No(refusal(it)) }
        val on = match.action == SpeechAction.ON
        if (!VoicePolicy.controllable(if (on) VoiceIntent.ON else VoiceIntent.OFF, target.family)) return no
        val action = if (on) VoiceAction.On else VoiceAction.Off
        return Part.Yes(listOf(VoiceMultiStep(VoiceStep(target.key, target.name, action))), VoicePartLine(target.name, action), null)
    }

    private fun refusal(reason: VoiceRefusal) =
        if (reason == VoiceRefusal.PROTECTED) VoiceSplitProblem.PROTECTED else VoiceSplitProblem.LOCK

    /** A sign or a decimal mark that may have been lost, or a minus, in any alternative. */
    private fun numberInDoubt(alternatives: List<String>): Boolean = alternatives.any { raw ->
        val text = raw.trim()
        val folded = VoiceText.fold(text, index.locale)
        grammar.signLost(text) || VoiceText.leadingMark(text) || grammar.hasMinusWord(folded) ||
            VoiceText.tokens(folded).any { it.startsWith("-") }
    }

    private fun hasAnd(name: String) = VoiceText.tokens(VoiceText.fold(name, index.locale)).any { it in ands }

    private fun names(plan: VoicePlan): List<String> = when (plan) {
        is VoicePlan.Ask -> plan.choices.map { it.name } + plan.rooms.map { it.room.name }
        is VoicePlan.Refused -> listOf(plan.name)
        is VoicePlan.Rejected -> listOf(plan.name)
        else -> emptyList()
    }

    companion object {
        const val MAX_PARTS = 4
        const val MAX_CHARS = 4 * VoiceInterpreter.MAX_CHARS
    }
}
