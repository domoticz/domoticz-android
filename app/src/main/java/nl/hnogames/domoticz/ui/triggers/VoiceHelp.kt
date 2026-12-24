package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.speech.VoiceCandidate
import nl.hnogames.domoticz.speech.VoiceCatalog
import nl.hnogames.domoticz.speech.VoiceQuantity
import nl.hnogames.domoticz.speech.VoiceTargetKind
import nl.hnogames.domoticz.speech.VoiceTemplates
import nl.hnogames.domoticz.ui.device.DeviceFamily

/** One line of the "What you can say" sheet; [VoiceHelp.lines] says which, the sheet turns them into localized text. */
sealed class VoiceHelpLine {
    /** No voice command is turned on. */
    object Empty : VoiceHelpLine()

    /** A phrase to say and the device it acts on ([device] null: no name, the sheet shows [deviceIdx]). Both are made safe to show. */
    data class Phrase(val phrase: String, val device: String?, val deviceIdx: Int) : VoiceHelpLine()

    /** A phrase that routines took over: saying it does what [used] tells, not what the trigger did. */
    data class Claimed(val phrase: String, val used: UsedBy) : VoiceHelpLine()

    /** What holds for the [Claimed] phrases. */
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

/** The pure content of the "What you can say" sheet. Display only: nothing here is stored or compared. */
object VoiceHelp {
    /** The most phrases listed; the rest is "+N more". */
    const val MAX_PHRASES = 8

    /**
     * The lines for the enabled voice [rows]: each phrase with its device, at most [max] of them and then "+N more", the on/off
     * grammar, and the tip. No enabled row gives [VoiceHelpLine.Empty] alone, or, with [builtin] (the on and off example of the
     * built-in commands), nothing before them. With [builtin] the list ends with [VoiceHelpLine.Builtin] and [VoiceHelpLine.Safety]. [onWord] and [offWord] are the words the matcher
     * splits off a phrase (display language); they are cleaned with [normalize], the matcher's own. Text is shown through [TriggerDisplayText].
     */
    fun lines(
        rows: List<TriggerRow>,
        onWord: String,
        offWord: String,
        normalize: (String?) -> String,
        max: Int = MAX_PHRASES,
        builtin: Pair<String, String>? = null,
        valueExample: String? = null,
        usedBy: (TriggerRow) -> UsedBy? = { null },
    ): List<VoiceHelpLine> {
        val enabled = rows.filter { it.draft.enabled }
        val out = ArrayList<VoiceHelpLine>()
        if (enabled.isEmpty()) {
            if (builtin == null) return listOf(VoiceHelpLine.Empty)
            return withBuiltin(out, builtin, valueExample, TriggerDisplayText.of(normalize(onWord)))
        }
        for (row in enabled.take(max.coerceAtLeast(1))) {
            val d = row.draft
            val phrase = TriggerDisplayText.of(d.key.id).ifBlank { TriggerDisplayText.of(d.name) }
            val used = usedBy(row)
            out.add(
                if (used != null) VoiceHelpLine.Claimed(phrase, used)
                else VoiceHelpLine.Phrase(phrase, TriggerDisplayText.of(d.deviceName).takeIf { it.isNotBlank() }, d.deviceIdx)
            )
        }
        if (out.any { it is VoiceHelpLine.Claimed }) out.add(VoiceHelpLine.RoutineNote)
        if (enabled.size > max.coerceAtLeast(1)) out.add(VoiceHelpLine.More(enabled.size - max.coerceAtLeast(1)))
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
