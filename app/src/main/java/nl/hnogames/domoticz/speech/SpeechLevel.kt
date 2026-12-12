package nl.hnogames.domoticz.speech

/** Maps the rms level of the recognizer (about -2..10 dB) to 0..1. */
object SpeechLevel {
    private const val MIN_DB = -2f
    private const val MAX_DB = 10f

    @JvmStatic
    fun normalize(rmsDb: Float): Float {
        if (rmsDb.isNaN()) return 0f
        return ((rmsDb - MIN_DB) / (MAX_DB - MIN_DB)).coerceIn(0f, 1f)
    }
}
