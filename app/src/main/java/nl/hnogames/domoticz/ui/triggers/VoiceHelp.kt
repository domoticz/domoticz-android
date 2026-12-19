package nl.hnogames.domoticz.ui.triggers

/** One line of the "What you can say" sheet; [VoiceHelp.lines] says which, the sheet turns them into localized text. */
sealed class VoiceHelpLine {
    /** No voice command is turned on. */
    object Empty : VoiceHelpLine()

    /** A phrase to say and the device it acts on ([device] null: no name, the sheet shows [deviceIdx]). Both are made safe to show. */
    data class Phrase(val phrase: String, val device: String?, val deviceIdx: Int) : VoiceHelpLine()

    /** [count] more phrases than are listed. */
    data class More(val count: Int) : VoiceHelpLine()

    /** "<phrase> on" and "<phrase> off", with the words of the display language. */
    data class Grammar(val on: String, val off: String) : VoiceHelpLine()

    /** The name of a command works as a phrase too. */
    object Tip : VoiceHelpLine()
}

/** The pure content of the "What you can say" sheet. Display only: nothing here is stored or compared. */
object VoiceHelp {
    /** The most phrases listed; the rest is "+N more". */
    const val MAX_PHRASES = 8

    /**
     * The lines for the enabled voice [rows]: each phrase with its device, at most [max] of them and then "+N more", the on/off
     * grammar, and the tip. No enabled row gives [VoiceHelpLine.Empty] alone. [onWord] and [offWord] are the words the matcher
     * splits off a phrase (display language); they are cleaned with [normalize], the matcher's own. Text is shown through [TriggerDisplayText].
     */
    fun lines(
        rows: List<TriggerRow>,
        onWord: String,
        offWord: String,
        normalize: (String?) -> String,
        max: Int = MAX_PHRASES,
    ): List<VoiceHelpLine> {
        val enabled = rows.filter { it.draft.enabled }
        if (enabled.isEmpty()) return listOf(VoiceHelpLine.Empty)
        val out = ArrayList<VoiceHelpLine>()
        for (row in enabled.take(max.coerceAtLeast(1))) {
            val d = row.draft
            val phrase = TriggerDisplayText.of(d.key.id).ifBlank { TriggerDisplayText.of(d.name) }
            out.add(VoiceHelpLine.Phrase(phrase, TriggerDisplayText.of(d.deviceName).takeIf { it.isNotBlank() }, d.deviceIdx))
        }
        if (enabled.size > max.coerceAtLeast(1)) out.add(VoiceHelpLine.More(enabled.size - max.coerceAtLeast(1)))
        val on = TriggerDisplayText.of(normalize(onWord))
        val off = TriggerDisplayText.of(normalize(offWord))
        if (on.isNotBlank() && off.isNotBlank()) out.add(VoiceHelpLine.Grammar(on, off))
        out.add(VoiceHelpLine.Tip)
        return out
    }
}
