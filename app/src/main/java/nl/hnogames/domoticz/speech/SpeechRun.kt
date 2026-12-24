package nl.hnogames.domoticz.speech

/** Pure: what saying (or choosing) a saved phrase does. */
object SpeechRun {
    /** A phrase a routine took over, or may have, is followed and never does [own], what it did before. */
    fun <D> send(dispatch: () -> D, ownMayFire: (D) -> Boolean, follow: (D) -> Unit, own: () -> Unit) {
        val routines = dispatch()
        if (ownMayFire(routines)) own() else follow(routines)
    }
}
