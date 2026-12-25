package nl.hnogames.domoticz.routines

/**
 * Text form of the last-run record. Key: `prefKey|id` (the pref key of the kind and the id of the entry). Value:
 * `epochMs|event|OUTCOME`. Nothing else is stored, in particular no password.
 */
object StarterRunCodec {
    private const val SEP = "|"

    /** The key of an entry; null when it has no id (nothing is recorded then). */
    fun key(kind: StarterKind, id: String?): String? = if (id == null) null else kind.prefKey + SEP + id

    /** The record in [raw]; null when it is missing or not exactly three valid fields. */
    fun decode(raw: String?): StarterLastRun? {
        if (raw == null) return null
        val parts = raw.split(SEP)
        if (parts.size != 3) return null
        val epoch = parts[0].toLongOrNull()?.takeIf { it >= 0 } ?: return null
        val event = StarterEvent.values().firstOrNull { it.name == parts[1] } ?: return null
        val outcome = RunOutcome.values().firstOrNull { it.name == parts[2] } ?: return null
        return StarterLastRun(epoch, event, outcome)
    }
}

object StarterRunLog {
    /**
     * The preferences file in which earlier versions kept when each starter last ran; the upgrade to routines reads it.
     * Not the default one, so it is never exported or imported.
     */
    const val FILE = "trigger_runs"
}
