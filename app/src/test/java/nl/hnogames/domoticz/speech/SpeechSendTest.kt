package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerOutcome
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechSendTest {
    private val texts = SpeechSendTexts("locks are not operated", "server gone")

    @Test fun rejectedKeepsServerReason() {
        assertEquals(SpeechEvent.SendFailed("nope"), SpeechSend.event(TriggerOutcome.REJECTED, "nope", texts))
        assertEquals(SpeechEvent.SendFailed("WRONG CODE"), SpeechSend.event(TriggerOutcome.WRONG_CODE, "WRONG CODE", texts))
    }

    @Test fun otherOutcomesMapToTheSheet() {
        assertEquals(SpeechEvent.SendOk, SpeechSend.event(TriggerOutcome.SENT, null, texts))
        assertEquals(SpeechEvent.SendFailed("locks are not operated"), SpeechSend.event(TriggerOutcome.REFUSED, null, texts))
        assertEquals(SpeechEvent.SendFailed("server gone"), SpeechSend.event(TriggerOutcome.SERVER_MISSING, null, texts))
        assertEquals(SpeechEvent.SendFailed(""), SpeechSend.event(TriggerOutcome.FAILED, null, texts))
    }
}
