package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.containers.SpeechInfo

/**
 * The pure parts of adding a voice trigger. The id of an entry is the normalized phrase and its name starts as the same text;
 * at runtime the matcher compares each heard alternative with both the normalized id and the normalized name, so the name is
 * a phrase people can say too. [normalize] is the matcher's own (display locale), never the device default.
 */
object StarterAddVoice {
    /** The longest phrase accepted, typed or spoken (counted after white space is collapsed). A longer one is refused, never cut. */
    const val MAX_PHRASE_CHARS = 200

    /** True when [raw], trimmed and with runs of white space made one space, is longer than [MAX_PHRASE_CHARS]. */
    fun tooLong(raw: String?): Boolean = raw.orEmpty().trim().replace(Regex("\\s+"), " ").length > MAX_PHRASE_CHARS

    /** The normalized [raw] phrase, or null when nothing is left of it. */
    fun phrase(raw: String?, normalize: (String?) -> String): String? = normalize(raw).takeIf { it.isNotEmpty() }

    /** The name offered on the last step: the whole phrase, without a cut or a device (the name is a phrase to say). */
    fun suggestion(s: AddStarterState): String = s.captured.orEmpty()

    /**
     * The entry for [s]: the id is the phrase, the name as typed (trimmed). It is enabled only when [turnOn] is set and a device
     * is linked. [password] is the device password from the link chain (null or blank: none); only kept with a device.
     */
    fun entry(s: AddStarterState): SpeechInfo =
        SpeechInfo().apply {
            id = s.captured
            name = s.name.trim()
        }
}
