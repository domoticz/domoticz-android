package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.speech.VoiceCandidate
import nl.hnogames.domoticz.speech.VoiceCatalog
import nl.hnogames.domoticz.speech.VoiceQuantity
import nl.hnogames.domoticz.speech.VoiceTargetKind
import nl.hnogames.domoticz.speech.VoiceTemplates
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.ui.device.DeviceFamily

/** One line of the "What you can say" sheet; [VoiceHelp.lines] says which, the sheet turns them into localized text. */
sealed class VoiceHelpLine {
    /** No voice command is turned on. */
    object Empty : VoiceHelpLine()

    /** A phrase to say and the names of the [routines] that use it. The phrase is made safe to show. */
    data class Phrase(val phrase: String, val routines: List<String>) : VoiceHelpLine()

    /** What holds for the [Phrase] lines. */
    object RoutineNote : VoiceHelpLine()

    /** [count] more phrases than are listed. */
    data class More(val count: Int) : VoiceHelpLine()

    /** "<phrase> on" and "<phrase> off", with the words of the display language. */
    data class Grammar(val on: String, val off: String) : VoiceHelpLine()

    /** The name of a command works as a phrase too. */
    object Tip : VoiceHelpLine()

    /** Without a saved phrase: [on] and [off] are examples of what to say, with a placeholder for the name. */
    data class Builtin(val on: String, val off: String) : VoiceHelpLine()

    /** A built-in example of setting a value, such as "set <name> to <value>". */
    data class BuiltinValue(val example: String) : VoiceHelpLine()

    /** A built-in command can be kept as a phrase; [on] is the word said after it. */
    data class SaveAs(val on: String) : VoiceHelpLine()

    /** Several commands in one sentence; [first] and [second] are examples of two of them. */
    data class Several(val first: String, val second: String) : VoiceHelpLine()

    /** Examples of switching a room, with the names of the user's own rooms. */
    data class Rooms(val lights: String, val all: String) : VoiceHelpLine()

    /** Examples of questions, with the names of the user's own devices. */
    data class Questions(val examples: List<String>) : VoiceHelpLine()

    /** Locks, security panels and protected devices are never operated by voice. */
    object Safety : VoiceHelpLine()
}

/** A phrase of a starter that is on, as it is listed. */
data class VoiceHelpPhrase(val phrase: String, val routines: List<String>)

/** The pure content of the "What you can say" sheet. Display only: nothing here is stored or compared. */
object VoiceHelp {
    /** The most phrases listed; the rest is "+N more". */
    const val MAX_PHRASES = 8

    /** The phrases of [entries] that are on, with the routines of [list] that use each. */
    fun phrases(list: RoutineList, entries: List<SpeechInfo>, normalize: (String?) -> String): List<VoiceHelpPhrase> =
        entries.filter { it.isEnabled }.map {
            VoiceHelpPhrase(
                TriggerDisplayText.of(normalize(it.id)).ifBlank { TriggerDisplayText.of(it.name) },
                RoutineHubSection.using(list, TriggerKind.SPEECH, it.id.orEmpty()),
            )
        }

    /**
     * The lines for the voice [phrases]: each with its routines, at most [max] of them and then "+N more", the on/off
     * grammar, and the tip. No phrase gives [VoiceHelpLine.Empty] alone, or, with [builtin] (the on and off example of the
     * built-in commands), nothing before them. With [builtin] the list ends with [VoiceHelpLine.Builtin] and [VoiceHelpLine.Safety]. [onWord] and [offWord] are the words the matcher
     * splits off a phrase (display language); they are cleaned with [normalize], the matcher's own. Text is shown through [TriggerDisplayText].
     */
    fun lines(
        phrases: List<VoiceHelpPhrase>,
        onWord: String,
        offWord: String,
        normalize: (String?) -> String,
        max: Int = MAX_PHRASES,
        builtin: Pair<String, String>? = null,
        valueExample: String? = null,
    ): List<VoiceHelpLine> {
        val out = ArrayList<VoiceHelpLine>()
        if (phrases.isEmpty()) {
            if (builtin == null) return listOf(VoiceHelpLine.Empty)
            return withBuiltin(out, builtin, valueExample, TriggerDisplayText.of(normalize(onWord)))
        }
        val shown = max.coerceAtLeast(1)
        phrases.take(shown).forEach { out.add(VoiceHelpLine.Phrase(it.phrase, it.routines)) }
        out.add(VoiceHelpLine.RoutineNote)
        if (phrases.size > shown) out.add(VoiceHelpLine.More(phrases.size - shown))
        val on = TriggerDisplayText.of(normalize(onWord))
        val off = TriggerDisplayText.of(normalize(offWord))
        if (on.isNotBlank() && off.isNotBlank()) out.add(VoiceHelpLine.Grammar(on, off))
        out.add(VoiceHelpLine.Tip)
        return if (builtin == null) out else withBuiltin(out, builtin, valueExample, on)
    }

    /**
     * The room line: switching the lights of the first of [rooms] on, and everything in the next one (or the same) off.
     * The patterns are those of the built-in commands. Null without a room, or in a language without room patterns.
     */
    fun roomLine(rooms: List<String>, lightPatterns: String, allPatterns: String, onPatterns: String, offPatterns: String): VoiceHelpLine.Rooms? {
        val names = rooms.map { TriggerDisplayText.of(it) }.filter { it.isNotBlank() }
        val first = names.firstOrNull() ?: return null
        val lights = VoiceTemplates.roomPhrase(lightPatterns, first) ?: return null
        val all = VoiceTemplates.roomPhrase(allPatterns, names.getOrElse(1) { first }) ?: return null
        val on = VoiceTemplates.examples(onPatterns, offPatterns, lights)?.first ?: return null
        val off = VoiceTemplates.examples(onPatterns, offPatterns, all)?.second ?: return null
        return VoiceHelpLine.Rooms(on, off)
    }

    /**
     * One example question per thing the [catalog] can be asked about, made from the first fitting pattern. Null when it
     * has nothing to ask about. Locks and protected devices are never named.
     */
    fun questionLine(
        catalog: VoiceCatalog, statePatterns: String, temperaturePatterns: String, setpointPatterns: String, powerPatterns: String,
    ): VoiceHelpLine.Questions? {
        val devices = (catalog.candidates + catalog.sensors).filter { it.key.kind == VoiceTargetKind.DEVICE && it.refused == null }
        fun name(fits: (VoiceCandidate) -> Boolean) =
            devices.filter(fits).map { TriggerDisplayText.of(it.name) }.firstOrNull { it.isNotBlank() }
        fun named(patterns: String, name: String?): String? =
            name?.let { n -> patterns.split('|').firstOrNull { "{name}" in it }?.replace("{name}", n) }
        val examples = listOfNotNull(
            named(statePatterns, name { it.light } ?: name { it.family == DeviceFamily.TOGGLE }),
            named(temperaturePatterns, name { VoiceQuantity.TEMPERATURE in it.quantities }),
            named(setpointPatterns, name { VoiceQuantity.SETPOINT in it.quantities }),
            powerPatterns.split('|').firstOrNull { "{name}" !in it && it.isNotBlank() }
                ?.takeIf { devices.any { VoiceQuantity.POWER in it.quantities } },
        )
        return if (examples.isEmpty()) null else VoiceHelpLine.Questions(examples)
    }

    private fun withBuiltin(out: MutableList<VoiceHelpLine>, builtin: Pair<String, String>, valueExample: String?, on: String): List<VoiceHelpLine> {
        out.add(VoiceHelpLine.Builtin(TriggerDisplayText.of(builtin.first), TriggerDisplayText.of(builtin.second)))
        valueExample?.let { TriggerDisplayText.of(it) }?.takeIf { it.isNotBlank() }?.let { out.add(VoiceHelpLine.BuiltinValue(it)) }
        if (on.isNotBlank()) out.add(VoiceHelpLine.SaveAs(on))
        out.add(VoiceHelpLine.Several(TriggerDisplayText.of(builtin.second), TriggerDisplayText.of(builtin.first)))
        out.add(VoiceHelpLine.Safety)
        return out
    }
}
