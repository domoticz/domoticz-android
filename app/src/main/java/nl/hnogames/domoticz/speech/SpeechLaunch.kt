package nl.hnogames.domoticz.speech

/** Pure rules for starting voice listening from a shortcut or a tile (no Android types, so unit tested). */
object SpeechLaunch {
    const val ACTION_LISTEN = "nl.hnogames.domoticz.action.LISTEN"
    const val SHORTCUT_ID = "start_listening"

    /** Not exported: only this app can start it, so a foreign app cannot spoof a listen request. */
    const val ALIAS_CLASS = "nl.hnogames.domoticz.VoiceListenAlias"

    enum class Ready { READY, NOT_PREMIUM, PREMIUM_UNKNOWN, SPEECH_OFF, NOTHING_TO_SAY }
    enum class ShortcutChange { PUBLISH, REMOVE, NONE }
    /** A listen request older than this is dropped (e.g. the app lock stayed up for minutes). */
    const val LISTEN_MAX_AGE_MS = 60_000L

    enum class Gate { NONE, WAIT, DROP, CHECK }

    /** Only the private alias counts: the same action sent straight to MainActivity is refused, as is a history relaunch. */
    @JvmStatic
    fun isListenRequest(action: String?, componentClass: String?, fromHistory: Boolean): Boolean =
        action == ACTION_LISTEN && componentClass == ALIAS_CLASS && !fromHistory

    /** [premium] null means not known yet. */
    @JvmStatic
    fun readiness(premium: Boolean?, speechEnabled: Boolean, savedCount: Int, templatesEnabled: Boolean): Ready = when {
        premium == false -> Ready.NOT_PREMIUM
        !speechEnabled -> Ready.SPEECH_OFF
        !SpeechEntry.menuVisible(speechEnabled, savedCount, templatesEnabled) -> Ready.NOTHING_TO_SAY
        premium == null -> Ready.PREMIUM_UNKNOWN
        else -> Ready.READY
    }

    /** Unknown premium never removes the shortcut once the prefs are ready. */
    @JvmStatic
    fun shortcutChange(
        premium: Boolean?, speechEnabled: Boolean, savedCount: Int, templatesEnabled: Boolean, present: Boolean,
    ): ShortcutChange {
        if (!SpeechEntry.menuVisible(speechEnabled, savedCount, templatesEnabled))
            return if (present) ShortcutChange.REMOVE else ShortcutChange.NONE
        return when (premium) {
            true -> if (present) ShortcutChange.NONE else ShortcutChange.PUBLISH
            false -> if (present) ShortcutChange.REMOVE else ShortcutChange.NONE
            null -> ShortcutChange.NONE
        }
    }

    /** When a pending listen request may open the sheet. A pending app lock always waits. */
    @JvmStatic
    fun gate(pending: Boolean, finishing: Boolean, welcomeDone: Boolean, authPending: Boolean, stateSaved: Boolean, ageMs: Long): Gate = when {
        !pending -> Gate.NONE
        ageMs < 0 || ageMs > LISTEN_MAX_AGE_MS -> Gate.DROP
        finishing || !welcomeDone -> Gate.DROP
        authPending || stateSaved -> Gate.WAIT
        else -> Gate.CHECK
    }
}
