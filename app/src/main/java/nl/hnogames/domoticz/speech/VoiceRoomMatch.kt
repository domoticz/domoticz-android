package nl.hnogames.domoticz.speech

/** A room as it was heard: which one, and what of it is meant. */
data class VoiceRoomChoice(val room: VoiceRoom, val scope: VoiceRoomScope)

/** A room that fits the heard words, with how well ([VoiceScore.score]); 1.0 is its exact folded name. */
data class VoiceRoomRanked(val choice: VoiceRoomChoice, val score: Double)

/** The rooms of a catalog with the words of their aliases, built once. */
class VoiceRoomIndex(catalog: VoiceCatalog, index: VoiceIndex) {
    private val entries: List<Pair<VoiceRoom, List<List<String>>>> =
        catalog.rooms.map { room -> room to VoiceText.aliases(room.name, index.locale).map { VoiceText.tokens(it) } }

    /**
     * Every room that the words of [nameTokens] may mean, one entry each with its best reading, best first. Nothing
     * without room patterns in the [grammar].
     */
    fun match(nameTokens: List<String>, grammar: VoiceGrammar): List<VoiceRoomRanked> {
        val readings = grammar.rooms(nameTokens)
        if (readings.isEmpty()) return emptyList()
        return entries.mapNotNull { (room, aliases) ->
            var best: VoiceRoomRanked? = null
            for ((scope, tokens) in readings) {
                val score = aliases.maxOfOrNull { VoiceScore.score(tokens, it, grammar.fillers) } ?: 0.0
                if (score >= VoiceScore.ASK && (best == null || score > best.score)) {
                    best = VoiceRoomRanked(VoiceRoomChoice(room, scope), score)
                }
            }
            best
        }.sortedByDescending { it.score }
    }
}

/** What the rooms add to the reading of one phrase. */
sealed class VoiceRoomDecision {
    /** The rooms do not change what the devices say. */
    object Device : VoiceRoomDecision()
    data class Run(val choice: VoiceRoomChoice) : VoiceRoomDecision()

    /** Ask about [rooms]; with [withDevices] the devices heard just as well are offered too. */
    data class Ask(val rooms: List<VoiceRoomChoice>, val withDevices: Boolean) : VoiceRoomDecision()
}

/** Pure: room against device. */
object VoiceRoomMatch {
    const val MAX_CHOICES = 3

    /**
     * [deviceScore] is the best score of the devices, scenes and groups for the same words, null when none fits. An exact
     * one of those wins over every room. Else an exact room name runs when it is one room and only its lights; more than
     * one, or everything in it, asks. A room that is only alike never runs: it asks, together with the devices when they
     * are about as good, and is passed over when they are clearly better.
     */
    @JvmStatic
    fun decide(rooms: List<VoiceRoomRanked>, deviceScore: Double?): VoiceRoomDecision {
        val top = rooms.firstOrNull() ?: return VoiceRoomDecision.Device
        val device = deviceScore ?: 0.0
        if (device >= 1.0) return VoiceRoomDecision.Device
        if (top.score >= 1.0) {
            val exact = rooms.filter { it.score >= 1.0 }.map { it.choice }
            val only = exact.singleOrNull()
            return if (only != null && only.scope == VoiceRoomScope.LIGHTS) VoiceRoomDecision.Run(only)
            else VoiceRoomDecision.Ask(exact.take(MAX_CHOICES), withDevices = false)
        }
        if (deviceScore != null && device - top.score >= VoiceScore.MARGIN) return VoiceRoomDecision.Device
        return VoiceRoomDecision.Ask(
            rooms.take(MAX_CHOICES).map { it.choice },
            withDevices = deviceScore != null && top.score - device < VoiceScore.MARGIN,
        )
    }
}
