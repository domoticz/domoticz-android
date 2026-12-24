package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.containers.SpeechInfo

/**
 * The pure parts of adding a voice trigger. The id of an entry is the normalized phrase and its name starts as the same text;
 * at runtime the matcher compares each heard alternative with both the normalized id and the normalized name, so the name is
 * a phrase people can say too. [normalize] is the matcher's own (display locale), never the device default.
 */
object TriggerAddVoice {
    /** The longest phrase accepted, typed or spoken (counted after white space is collapsed). A longer one is refused, never cut. */
    const val MAX_PHRASE_CHARS = 200

    /** True when [raw], trimmed and with runs of white space made one space, is longer than [MAX_PHRASE_CHARS]. */
    fun tooLong(raw: String?): Boolean = raw.orEmpty().trim().replace(Regex("\\s+"), " ").length > MAX_PHRASE_CHARS

    /** The normalized [raw] phrase, or null when nothing is left of it. */
    fun phrase(raw: String?, normalize: (String?) -> String): String? = normalize(raw).takeIf { it.isNotEmpty() }

    /** The stored row whose id or name says [phrase]. */
    fun existing(rows: List<TriggerRow>, phrase: String?, normalize: (String?) -> String): TriggerRow? {
        val p = normalize(phrase)
        if (p.isEmpty()) return null
        return rows.firstOrNull { normalize(it.draft.key.id) == p || normalize(it.draft.name) == p }
    }

    /** The name offered on the last step: the whole phrase, without a cut or a device (the name is a phrase to say). */
    fun suggestion(s: AddTriggerState): String = s.captured.orEmpty()

    /**
     * True when [name] is already the phrase or the name of another entry (not the one with [exceptKey]). Blank never counts.
     * Two entries answering to one spoken text would be ambiguous.
     */
    fun nameTaken(rows: List<TriggerRow>, name: String?, exceptKey: TriggerKey?, normalize: (String?) -> String): Boolean {
        val n = normalize(name)
        if (n.isEmpty()) return false
        return rows.any { it.draft.key != exceptKey && (normalize(it.draft.key.id) == n || normalize(it.draft.name) == n) }
    }

    /**
     * The entry for [s]: the id is the phrase, the name as typed (trimmed). It is enabled only when [turnOn] is set and a device
     * is linked. [password] is the device password from the link chain (null or blank: none); only kept with a device.
     */
    fun entry(s: AddTriggerState, serverId: String?, serverName: String?, password: String?, turnOn: Boolean): SpeechInfo =
        SpeechInfo().apply {
            id = s.captured
            name = s.name.trim()
            switchIdx = if (s.hasDevice) s.deviceIdx else 0
            switchName = if (s.hasDevice) s.deviceName else null
            value = if (s.hasDevice) s.value else null
            isSceneOrGroup = s.hasDevice && s.isSceneOrGroup
            switchPassword = if (s.hasDevice) password.orEmpty() else ""
            isEnabled = turnOn && s.enabledOnSave
            this.serverId = serverId
            this.serverName = serverName
        }
}
