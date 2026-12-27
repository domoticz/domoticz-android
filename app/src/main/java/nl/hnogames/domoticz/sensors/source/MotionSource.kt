package nl.hnogames.domoticz.sensors.source

/** The sensors which only tell their value to a listener. */
enum class Motion { LIGHT, PRESSURE, PROXIMITY, HINGE, STEPS }

interface MotionSource {
    /** Reads these together, so that [value] does not wait for one after the other. */
    fun prepare(motions: Set<Motion>) {}

    /** Null when the sensor gave nothing, as in the background. */
    fun value(motion: Motion): Float? = null
}
