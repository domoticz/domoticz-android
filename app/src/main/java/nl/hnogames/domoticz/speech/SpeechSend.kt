package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.routines.RunOutcome

/** The texts a failed send needs; the sheet shows its own text for an empty reason. */
data class SpeechSendTexts(val refusedLock: String, val serverMissing: String, val signInNeeded: String = "")

/** Pure: what the voice sheet is told of a send. */
object SpeechSend {
    /** What the sheet is told of a finished run; [reason] is the server's own words for a refusal. */
    @JvmStatic
    fun event(outcome: RunOutcome, reason: String?, texts: SpeechSendTexts): SpeechEvent = when (outcome) {
        RunOutcome.SENT -> SpeechEvent.SendOk
        RunOutcome.REFUSED -> SpeechEvent.SendFailed(texts.refusedLock)
        RunOutcome.SERVER_MISSING -> SpeechEvent.SendFailed(texts.serverMissing)
        RunOutcome.SIGN_IN_NEEDED -> SpeechEvent.SendFailed(texts.signInNeeded)
        RunOutcome.REJECTED, RunOutcome.WRONG_CODE -> SpeechEvent.SendFailed(reason.orEmpty())
        RunOutcome.FAILED, RunOutcome.NOTHING_TO_SEND -> SpeechEvent.SendFailed("")
    }
}
