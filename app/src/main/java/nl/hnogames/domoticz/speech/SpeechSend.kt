package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerOutcome

/** The texts a failed send needs; the sheet shows its own text for an empty reason. */
data class SpeechSendTexts(val refusedLock: String, val serverMissing: String)

/** Pure: what the voice sheet is told of a send. */
object SpeechSend {
    /** What the sheet is told of a finished run; [reason] is the server's own words for a refusal. */
    @JvmStatic
    fun event(outcome: TriggerOutcome, reason: String?, texts: SpeechSendTexts): SpeechEvent = when (outcome) {
        TriggerOutcome.SENT -> SpeechEvent.SendOk
        TriggerOutcome.REFUSED -> SpeechEvent.SendFailed(texts.refusedLock)
        TriggerOutcome.SERVER_MISSING -> SpeechEvent.SendFailed(texts.serverMissing)
        TriggerOutcome.REJECTED, TriggerOutcome.WRONG_CODE -> SpeechEvent.SendFailed(reason.orEmpty())
        TriggerOutcome.FAILED, TriggerOutcome.NOTHING_TO_SEND -> SpeechEvent.SendFailed("")
    }
}
