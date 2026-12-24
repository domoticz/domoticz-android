package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.ui.triggers.TriggerAccess

/** Pure: what saying (or choosing) a saved phrase does. */
object SpeechRun {
    /**
     * A phrase a routine took over, or may have, is followed and never does [own], what it did before. The key that
     * routines, claims and the run log know the phrase of [info] by (not the text as it was stored) is made here and
     * handed to [dispatch], [follow] and [own]; [claimed] gives the keys in use (see [SpeechClaimKey]).
     */
    fun <D> send(
        info: SpeechInfo, normalize: (String?) -> String, claimed: () -> Set<String>,
        dispatch: (String?) -> D, ownMayFire: (D) -> Boolean, follow: (D, String?) -> Unit, own: (String?) -> Unit,
    ) {
        val key = TriggerAccess.speech(normalize, claimed).runId(info)
        val routines = dispatch(key)
        if (ownMayFire(routines)) own(key) else follow(routines, key)
    }
}
