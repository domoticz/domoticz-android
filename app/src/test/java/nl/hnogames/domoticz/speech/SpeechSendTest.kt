package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.routines.RunOutcome
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechSendTest {
    private val texts = SpeechSendTexts("locks are not operated", "server gone")

    @Test fun rejectedKeepsServerReason() {
        assertEquals(SpeechEvent.SendFailed("nope"), SpeechSend.event(RunOutcome.REJECTED, "nope", texts))
        assertEquals(SpeechEvent.SendFailed("WRONG CODE"), SpeechSend.event(RunOutcome.WRONG_CODE, "WRONG CODE", texts))
    }

    @Test fun otherOutcomesMapToTheSheet() {
        assertEquals(SpeechEvent.SendOk, SpeechSend.event(RunOutcome.SENT, null, texts))
        assertEquals(SpeechEvent.SendFailed("locks are not operated"), SpeechSend.event(RunOutcome.REFUSED, null, texts))
        assertEquals(SpeechEvent.SendFailed("server gone"), SpeechSend.event(RunOutcome.SERVER_MISSING, null, texts))
        assertEquals(SpeechEvent.SendFailed(""), SpeechSend.event(RunOutcome.FAILED, null, texts))
    }
}
