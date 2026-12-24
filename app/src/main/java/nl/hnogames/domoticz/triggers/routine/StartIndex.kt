package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.triggers.TriggerKind

/** The stored routines, read when asked. */
interface StartSources {
    fun routines(): List<Routine>

    /** False when [routines] leaves something out because it cannot be read. */
    fun routinesReadable(): Boolean = true
}

/** What the screens show and count of what the phone can be started by. */
class StartIndex(
    private val sources: StartSources,
    /** How phrases are compared. */
    private val normalize: (String?) -> String = { it.orEmpty() },
) {
    fun qrCount(): Int =
        sources.routines().flatMap { it.triggers }.filter { it.kind == TriggerKind.QR }.distinctBy { it.source }.size

    /** What can be said, switched on or not: every phrase and alias. Null when there is none. */
    fun phrases(): List<SpeechInfo>? = entries(aliases = true)

    /** As [phrases], one entry for each phrase, for a list the user reads. */
    fun shownPhrases(): List<SpeechInfo>? = entries(aliases = false)

    private fun entries(aliases: Boolean): List<SpeechInfo>? =
        RoutinePhrases.entries(sources.routines(), aliases, normalize).ifEmpty { null }

    /** How many voice phrases are stored, switched on or not. */
    fun phraseCount(): Int = shownPhrases()?.size ?: 0

    /** Whether phrases are missing because the routines cannot be read. */
    fun routinesUnreadable(): Boolean = !sources.routinesReadable()

    /** [phraseCount] for whether voice can be opened: with unreadable routines it has that to say. */
    fun readyCount(): Int = if (routinesUnreadable()) maxOf(1, phraseCount()) else phraseCount()
}
