package nl.hnogames.domoticz.ui.device.history

/** What a request to enable or disable a timer came to. */
sealed interface WriteOutcome {
    data object Ok : WriteOutcome

    /** The server answered, but not with status OK; [message] is its reason, if any. */
    data class Refused(val message: String?) : WriteOutcome

    /** No usable answer. [forbidden]: the server said HTTP 403 (the user is not an admin). */
    data class Failed(val error: Exception?, val forbidden: Boolean = false) : WriteOutcome
}

/** Sets the active state of a timer of [HistorySubject] on the server. The callback runs on the main thread. */
interface TimerWriter {
    fun setActive(subject: HistorySubject, timerIdx: Int, active: Boolean, cb: (WriteOutcome) -> Unit)
}
