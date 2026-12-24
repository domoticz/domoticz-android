package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.ui.triggers.TriggerAddVoice
import nl.hnogames.domoticz.ui.triggers.TriggerRow
import org.json.JSONObject
import java.util.Locale

/**
 * A command that ran and can be kept as a saved phrase: [phrase] is the suggestion, [word] the on or off word that has to
 * follow it, as a saved phrase said alone toggles.
 */
data class VoiceSaveOffer(
    val phrase: String, val word: String, val key: VoiceKey, val name: String, val serverId: String?, val serverName: String?,
)

sealed class VoiceSaveCheck {
    data class Ok(val entry: SpeechInfo) : VoiceSaveCheck()

    /** [phrase], or the phrase with its on or off word, is a saved phrase or a routine's already. */
    data class Exists(val phrase: String) : VoiceSaveCheck()

    /** Empty, too long, or it would change what something that can be said today means. */
    data class Unusable(val phrase: String) : VoiceSaveCheck()
}

/** Pure: which commands can be saved as a phrase, and whether a typed phrase does again what was done. */
class VoiceSaveAs(
    private val onWord: String,
    private val offWord: String,
    private val grammar: VoiceGrammar,
    private val locale: Locale,
    private val normalize: (String?) -> String,
    /** The catalog of the server the command went to. */
    private val index: VoiceIndex,
    /** The "and" words that join commands in one sentence, separated by `|`. */
    andWords: String,
    private val isQuestion: (String) -> Boolean,
) {
    private val ands = andWords.split('|').map { VoiceText.fold(it, locale) }.filter { it.isNotEmpty() }.toSet()

    /** Null unless [step] switches one device, scene or group on or off: a saved phrase can say nothing else exactly. */
    fun offer(heard: String, step: VoiceStep, serverId: String?, serverName: String?): VoiceSaveOffer? {
        if (step.key.kind == VoiceTargetKind.ROOM) return null
        val word = normalize(
            when (step.action) {
                VoiceAction.On -> onWord
                VoiceAction.Off -> offWord
                is VoiceAction.Value -> return null
            }
        )
        // the matcher splits off one word only
        if (word.isEmpty() || ' ' in word) return null
        val said = normalize(heard)
        val suggestion = listOf(if (said.endsWith(" $word")) said.removeSuffix(" $word") else said, normalize(step.name))
            .firstOrNull { usable(it, step.key) }.orEmpty()
        return VoiceSaveOffer(suggestion, word, step.key, step.name, serverId, serverName)
    }

    /**
     * A saved phrase wins over the built-in commands and toggles when said alone, so it must not be one of those, nor end in
     * an on or off word (which would then be read as part of the phrase), nor take the place of another thing or a room,
     * nor read as a question with its word behind it, nor hold a command next to an "and" word.
     */
    private fun usable(phrase: String, key: VoiceKey): Boolean =
        phrase.isNotEmpty() && phrase.substringAfterLast(' ') !in setOf(normalize(onWord), normalize(offWord)) &&
            grammar.parse(VoiceText.fold(phrase, locale)).isEmpty() && !joinsCommands(phrase) &&
            listOf(onWord, offWord).none { isQuestion("$phrase ${normalize(it)}") } && !takesOver(phrase, key)

    /** True when an "and" word cuts [phrase] into parts of which one reads as a command ("kitchen off and bedroom"). */
    private fun joinsCommands(phrase: String): Boolean {
        val parts = mutableListOf(mutableListOf<String>())
        for (token in VoiceText.tokens(VoiceText.fold(phrase, locale))) {
            if (token in ands) parts.add(mutableListOf()) else parts.last().add(token)
        }
        return parts.size > 1 && parts.any { grammar.parse(it.joinToString(" ")).isNotEmpty() }
    }

    /** True when "[phrase]", alone or with its word, names something else than [key] today. */
    private fun takesOver(phrase: String, key: VoiceKey): Boolean {
        val words = VoiceText.fold(phrase, locale)
        if (index.catalog.rooms.any { VoiceText.fold(it.name, locale) == words }) return true
        if (index.catalog.candidates.any { it.key != key && words in VoiceText.aliases(it.name, locale) }) return true
        return listOf(onWord, offWord).any { word ->
            when (val plan = VoiceInterpreter.interpret(listOf("$phrase ${normalize(word)}"), grammar, index)) {
                is VoicePlan.Run -> plan.steps.any { it.key != key }
                is VoicePlan.Ask -> plan.rooms.isNotEmpty() || plan.choices.any { it.key != key }
                is VoicePlan.None -> false
                else -> true
            }
        }
    }

    /** [raw] is what the user confirmed; [claimed] are the phrases routines use. */
    fun check(raw: String, offer: VoiceSaveOffer, rows: List<TriggerRow>, claimed: Set<String>): VoiceSaveCheck {
        val phrase = TriggerAddVoice.phrase(raw, normalize) ?: return VoiceSaveCheck.Unusable(raw)
        if (TriggerAddVoice.tooLong(raw) || !usable(phrase, offer.key)) return VoiceSaveCheck.Unusable(phrase)
        taken(phrase, rows, claimed)?.let { return VoiceSaveCheck.Exists(it) }
        return VoiceSaveCheck.Ok(
            SpeechInfo().apply {
                id = phrase
                name = phrase
                switchIdx = offer.key.idx
                switchName = offer.name
                value = null
                isSceneOrGroup = offer.key.kind == VoiceTargetKind.SCENE || offer.key.kind == VoiceTargetKind.GROUP
                switchPassword = ""
                isEnabled = true
                serverId = offer.serverId
                serverName = offer.serverName
            }
        )
    }

    /** What of [phrase], alone or with its on or off word, is a saved phrase or a routine's already; null when free. */
    fun taken(phrase: String, rows: List<TriggerRow>, claimed: Set<String>): String? {
        val routine = claimed.map(normalize).toSet()
        return listOf(phrase, "$phrase ${normalize(onWord)}", "$phrase ${normalize(offWord)}")
            .firstOrNull { it in routine || TriggerAddVoice.nameTaken(rows, it, null, normalize) }
    }

    companion object {
        /** For the saved state while the dialog is open; holds no password. */
        @JvmStatic
        fun encode(o: VoiceSaveOffer): String = JSONObject()
            .put("p", o.phrase).put("w", o.word).put("k", o.key.kind.name).put("i", o.key.idx).put("n", o.name)
            .put("sid", o.serverId ?: JSONObject.NULL).put("sname", o.serverName ?: JSONObject.NULL)
            .toString()

        @JvmStatic
        fun decode(saved: String?): VoiceSaveOffer? = runCatching {
            val o = JSONObject(saved!!)
            val kind = o.getString("k")
            VoiceSaveOffer(
                o.getString("p"), o.getString("w"),
                VoiceKey(VoiceTargetKind.values().first { it.name == kind }, o.getInt("i")), o.getString("n"),
                if (o.isNull("sid")) null else o.getString("sid"), if (o.isNull("sname")) null else o.getString("sname"),
            )
        }.getOrNull()
    }
}
