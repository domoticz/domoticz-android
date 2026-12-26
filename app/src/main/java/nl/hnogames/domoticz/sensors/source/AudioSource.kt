package nl.hnogames.domoticz.sensors.source

enum class VolumeStream { ALARM, CALL, MUSIC, RING, NOTIFICATION, SYSTEM, ACCESSIBILITY, DIAL_TONE, ASSISTANT }

class VolumeRaw(val current: Int, val max: Int)

/** What the phone says about its sound, unmapped. Null when it cannot be read. */
interface AudioSource {
    fun mode(): Int? = null

    /** The types of the connected outputs. */
    fun outputs(): List<Int>? = null
    fun microphoneMuted(): Boolean? = null
    fun musicPlaying(): Boolean? = null

    /** Whether the loudspeaker is where the sound goes; it says nothing without a call. */
    fun speakerphone(): Boolean? = null
    fun volume(stream: VolumeStream): VolumeRaw? = null
}
