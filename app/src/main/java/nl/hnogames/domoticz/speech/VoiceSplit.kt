package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.routines.engine.LonePhrase
import nl.hnogames.domoticz.routines.engine.OldPin
import nl.hnogames.domoticz.routines.engine.RoutineChecks
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.routines.engine.RoutinePhrases

/** One send of a sentence with several commands; a member of a room part keeps the room, to be checked against it. */
data class VoiceMultiStep(
    val step: VoiceStep,
    val roomIdx: Int? = null,
    val scope: VoiceRoomScope? = null,
    /** The routine phrase this step stands for, checked again when it is run. */
    val routine: LonePhrase? = null,
)

/** What the sheet shows of one part before it is run; [count] is the devices of a room part. */
data class VoicePartLine(val name: String, val action: VoiceAction, val room: Boolean = false, val count: Int = 0)

/** Why a sentence with several commands is not run at all. */
/**
 * What a tap on [several] does: the sheet may have been open for long, and a routine can have changed since its parts
 * were read. [now] are the routine phrases as they are now.
 */
internal fun severalTapped(several: SpeechUiState.Several, now: List<LonePhrase>): SpeechEvent =
    if (RoutinePhrases.stillLone(several.steps, now)) SpeechEvent.RunSeveral
    else SpeechEvent.SeveralRefused(several.steps.first { it.routine != null }.step.name, VoiceSplitProblem.CHANGED)

enum class VoiceSplitProblem {
    UNCLEAR, QUESTION, EVERYTHING, PHRASE, LOCK, PROTECTED, CONFLICT, SCENE_OR_GROUP, TOO_MANY_PARTS, TOO_MANY, NUMBER,

    /** A routine changed after the commands were shown. */
    CHANGED
}

/**
 * Pure: reads a sentence as several commands joined by an "and" word. Either every part is a clear, allowed command or
 * nothing is run. Nothing is sent from here.
 *
 * A part without a verb takes the one of the part before it, only when that one stands in front of the name
 * ("turn on kitchen and hall"). A saved phrase can be a part when it says on or off and nothing else is needed to run it.
 * A routine's phrase can only be one when the routine does no more than such a saved phrase (see [LonePhrase]).
 */
class VoiceSplit(
    private val grammar: VoiceGrammar,
    private val index: VoiceIndex,
    andWords: String,
    private val matcher: SpeechMatcher,
    private val commands: List<SpeechInfo>,
    /** The phrases routines use; null when that cannot be told, and then no saved phrase can be a part. */
    private val routinePhrases: Set<String>?,
    private val isQuestion: (String) -> Boolean,
    private val lone: List<LonePhrase> = emptyList(),
    /** What entries stored before know the catalog's server by. */
    private val oldPin: OldPin? = null,
) {
    private val ands = andWords.split('|').map { VoiceText.fold(it, index.locale) }.filter { it.isNotEmpty() }.toSet()
    private val routinePhrasesFolded = routinePhrases.orEmpty().map(::fold).toSet()
    private val onWord = fold(matcher.on)
    private val offWord = fold(matcher.off)
    private val targetNames by lazy {
        (index.catalog.candidates.flatMap { VoiceText.aliases(it.name, index.locale) } + index.catalog.rooms.map { fold(it.name) })
            .map(::bare).toSet()
    }

    /**
     * [whole] is what the sentence reads as in one piece. A lock or a protected thing in a part of any alternative refuses
     * everything. Else [whole] stays when it switches something, or names something with an "and" in its name; else the
     * parts are read, from the first alternative. A first alternative that is exactly a name or a saved phrase with an
     * "and" in it is never taken apart.
     */
    fun plan(alternatives: List<String>, whole: VoicePlan): VoicePlan {
        val heard = alternatives.firstOrNull { it.isNotBlank() }?.trim() ?: return whole
        if (exactWithAnd(heard)) return whole
        forbidden(alternatives)?.let { return it }
        if (whole is VoicePlan.Run || whole is VoicePlan.Room || names(whole).any(::hasAnd)) return whole
        if (heard.length > MAX_CHARS) return whole
        val parts = split(fold(heard))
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
        if (mayOverlap(steps.values.map { it.step })) return VoicePlan.NotAll(heard, VoiceSplitProblem.SCENE_OR_GROUP)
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

    /**
     * The members of a scene or group are not read here, so it may hold any other thing said: a scene goes with nothing
     * else, a group with nothing that asks for something else than it does.
     */
    private fun mayOverlap(steps: List<VoiceStep>): Boolean = steps.size > 1 && steps.any { s ->
        s.key.kind == VoiceTargetKind.SCENE || s.key.kind == VoiceTargetKind.GROUP &&
            steps.any { it !== s && (it.action != s.action || it.action is VoiceAction.Value) }
    }

    /**
     * The first part of any alternative that names a lock or a protected thing. When the sentence is heard as several
     * commands, an alternative without an "and" that names one refuses it too: that may be what was said.
     */
    private fun forbidden(alternatives: List<String>): VoicePlan.NotAll? {
        val first = split(fold(alternatives.firstOrNull { it.isNotBlank() }.orEmpty().trim()))
        val several = first.size > 1 && (grammar.parse(first[0]).isNotEmpty() || saved(first[0]) != null)
        for (raw in alternatives) {
            val text = raw.trim()
            if (text.isEmpty() || text.length > MAX_CHARS || exactWithAnd(text)) continue
            val parts = split(fold(text))
            if (parts.size < 2) {
                if (several) refusedName(fold(text))?.let { return VoicePlan.NotAll(fold(text), it) }
                continue
            }
            var verb: VoiceParse? = null
            for (part in parts) {
                val read = read(part, verb)
                if (read is Part.Yes) {
                    verb = read.verb
                    continue
                }
                val problem = (read as Part.No).problem.takeIf { it == VoiceSplitProblem.LOCK || it == VoiceSplitProblem.PROTECTED }
                    ?: refusedName(part)
                if (problem != null) return VoicePlan.NotAll(part, problem)
            }
        }
        return null
    }

    /** For a part that cannot be run anyway: whether what it names is refused. */
    private fun refusedName(part: String): VoiceSplitProblem? {
        saved(part)?.let { saved ->
            saved.infos.forEach { info -> target(info)?.refused?.let { return refusal(it) } }
            lone(saved.text)?.let { phrase -> target(phrase.idx, phrase.isSceneOrGroup)?.refused?.let { return refusal(it) } }
        }
        val text = if (grammar.parse(part).isEmpty()) "$part $onWord" else part
        return (VoiceInterpreter.interpret(listOf(text), grammar, index) as? VoicePlan.Refused)?.let { refusal(it.reason) }
    }

    /** The whole of [text] is the name of a thing or a saved phrase, and that has an "and" word in it. */
    private fun exactWithAnd(text: String): Boolean {
        val folded = fold(text)
        if (VoiceText.tokens(folded).none { it in ands }) return false
        val saved = saved(folded)
        if (saved != null && VoiceText.tokens(saved.text).any { it in ands }) return true
        val said = grammar.parse(folded).map { it.nameTokens.joinToString(" ") } + bare(folded)
        return said.any { name -> name in targetNames && VoiceText.tokens(name).any { it in ands } }
    }

    private fun fold(text: String?) = VoiceText.fold(text, index.locale)

    private fun bare(folded: String) = VoiceText.tokens(folded).filter { it !in grammar.fillers }.joinToString(" ")

    private sealed class Part {
        class Yes(val steps: List<VoiceMultiStep>, val line: VoicePartLine, val verb: VoiceParse?, val skipped: Int = 0) : Part()
        class No(val problem: VoiceSplitProblem) : Part()
    }

    private fun read(part: String, verb: VoiceParse?): Part {
        if (isQuestion(part)) return Part.No(VoiceSplitProblem.QUESTION)
        saved(part)?.let { return phrase(it, part) }
        var text = part
        if (grammar.parse(part).isEmpty()) {
            // a part with its own on or off word does not take the verb of another
            if (VoiceText.tokens(part).any { it == onWord || it == offWord }) return Part.No(VoiceSplitProblem.UNCLEAR)
            // the verb of the part before, when it stands in front of the name
            val pattern = verb?.pattern?.takeIf { it.endsWith("{name}") } ?: return Part.No(VoiceSplitProblem.UNCLEAR)
            text = pattern.replace("{name}", part)
        }
        val own = grammar.parse(fold(text)).firstOrNull()?.takeIf { it.value == null }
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

    /** A saved phrase or a routine's ([infos] empty) that was said as [text], with the [action] that followed it. */
    private class Saved(val text: String, val action: SpeechAction, val infos: List<SpeechInfo>)

    /**
     * What a part that is a saved phrase or a routine's comes to; null when it is neither. Both sides are folded, so that
     * accents and punctuation cannot hide a phrase.
     */
    private fun saved(part: String): Saved? {
        val said = ArrayList<Pair<String, SpeechAction>>()
        said.add(part to SpeechAction.TOGGLE)
        val word = part.substringAfterLast(' ')
        val action = if (word == onWord) SpeechAction.ON else if (word == offWord) SpeechAction.OFF else null
        if (action != null && ' ' in part) said.add(part.substringBeforeLast(' ') to action)
        for ((text, act) in said) {
            val hits = commands.filter { text == fold(it.id) || text == fold(it.name) }
            if (hits.isNotEmpty()) return Saved(text, act, hits)
            // the full phrase of a routine comes before a shorter phrase with an on or off word behind it
            if (text in routinePhrasesFolded) return Saved(text, act, emptyList())
        }
        return null
    }

    private fun lone(text: String) = lone.singleOrNull { phrase -> phrase.names.any { fold(it) == text } }

    private fun target(info: SpeechInfo) = target(info.switchIdx, info.isSceneOrGroup)

    private fun target(idx: Int, sceneOrGroup: Boolean): VoiceCandidate? = index.catalog.candidates.firstOrNull {
        it.key.idx == idx &&
            (it.key.kind == VoiceTargetKind.SCENE || it.key.kind == VoiceTargetKind.GROUP) == sceneOrGroup &&
            it.key.kind != VoiceTargetKind.ROOM
    }

    private fun phrase(saved: Saved, part: String): Part {
        val no = Part.No(VoiceSplitProblem.PHRASE)
        val held = routinePhrases ?: return no
        val keys = saved.infos.map { info -> SpeechPhraseKey.of(info.id, matcher::normalize) { held } }
        if (part in routinePhrasesFolded || saved.text in routinePhrasesFolded || keys.any { it in held }) return routine(saved, keys)
        if (saved.action == SpeechAction.TOGGLE) return no
        val enabled = saved.infos.filter { it.isEnabled }
        // two phrases that fold to the same words for different things cannot be told apart
        if (enabled.distinctBy { it.switchIdx to it.isSceneOrGroup }.size != 1) return no
        val info = enabled.first()
        if (!info.value.isNullOrEmpty() || !info.switchPassword.isNullOrEmpty()) return no
        if (info.serverId != null && info.serverId != index.catalog.serverId &&
            oldPin?.means(info.serverId, info.serverName) != true
        ) return no
        val target = target(info) ?: return no
        target.refused?.let { return Part.No(refusal(it)) }
        return switching(target, saved.action == SpeechAction.ON)
    }

    /** A routine's phrase as a part: only for a routine that does nothing but switch, and by the word that was said. */
    private fun routine(saved: Saved, keys: List<String?>): Part {
        val no = Part.No(VoiceSplitProblem.PHRASE)
        val phrase = lone(saved.text) ?: return no
        // an entry of the list by these words must be that routine's, and switched on
        if (saved.infos.any { !it.isEnabled } || keys.any { it != phrase.source }) return no
        val said = when (saved.action) {
            SpeechAction.ON -> RoutineCommand.ON
            SpeechAction.OFF -> RoutineCommand.OFF
            SpeechAction.TOGGLE -> null
        }
        val command = if (phrase.command == RoutineCommand.FOLLOW_TRIGGER) said ?: return no else phrase.command
        if (said != null && said != command) return no
        if (!phrase.activeServer && !onItsServer(phrase)) return no
        val target = target(phrase.idx, phrase.isSceneOrGroup) ?: return no
        target.refused?.let { return Part.No(refusal(it)) }
        // an idx can be reused, as for the routine's own run
        if (!phrase.exact && !RoutineChecks.sameName(target.name, phrase.name, index.locale)) return no
        val part = switching(target, command == RoutineCommand.ON)
        return if (part is Part.Yes) Part.Yes(part.steps.map { it.copy(routine = phrase) }, part.line, part.verb) else part
    }

    /** A server known by name only may be any server of that name: such a routine is not a part. */
    private fun onItsServer(phrase: LonePhrase) = phrase.serverId != null && phrase.serverId == index.catalog.serverId &&
        (phrase.serverName == null || phrase.serverName == index.catalog.serverName) ||
        oldPin?.means(phrase.serverId, phrase.serverName) == true

    private fun switching(target: VoiceCandidate, on: Boolean): Part {
        val no = Part.No(VoiceSplitProblem.PHRASE)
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
