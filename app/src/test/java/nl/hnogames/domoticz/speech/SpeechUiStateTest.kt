package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SpeechUiStateTest {
    private fun info(name: String) = SpeechInfo().apply { this.name = name; id = name }
    private fun reduce(s: SpeechUiState, e: SpeechEvent) = SpeechReducer.reduce(s, e)
    private val listening = SpeechUiState.Listening
    private val lamp = info("lamp")

    @Test fun startListens() = assertEquals(listening, reduce(SpeechUiState.Idle, SpeechEvent.Start))
    @Test fun startAfterAnErrorListens() =
        assertEquals(listening, reduce(SpeechUiState.Error(SpeechErrorKind.RETRY), SpeechEvent.Start))

    @Test fun endOfSpeechProcesses() = assertEquals(SpeechUiState.Processing, reduce(listening, SpeechEvent.EndOfSpeech))
    @Test fun endOfSpeechIgnoredOutsideListening() =
        assertSame(SpeechUiState.Idle, reduce(SpeechUiState.Idle, SpeechEvent.EndOfSpeech))

    @Test fun matchedSends() = assertEquals(
        SpeechUiState.Sending("lamp", SpeechAction.ON),
        reduce(SpeechUiState.Processing, SpeechEvent.Heard(SpeechMatch.Matched(lamp, SpeechAction.ON, "lamp on")))
    )

    @Test fun disabledGoesToDisabled() = assertEquals(
        SpeechUiState.Disabled("lamp"),
        reduce(listening, SpeechEvent.Heard(SpeechMatch.Disabled(lamp, "lamp")))
    )

    @Test fun notFoundKeepsTheSuggestions() = assertEquals(
        SpeechUiState.NotUnderstood("lam", listOf(lamp)),
        reduce(listening, SpeechEvent.Heard(SpeechMatch.NotFound("lam", listOf(lamp))))
    )

    @Test fun nothingHeardIsARetry() = assertEquals(
        SpeechUiState.Error(SpeechErrorKind.RETRY),
        reduce(listening, SpeechEvent.Heard(SpeechMatch.NotFound("", emptyList())))
    )

    @Test fun lateResultAfterCancelIsDropped() = assertSame(
        SpeechUiState.Idle,
        reduce(SpeechUiState.Idle, SpeechEvent.Heard(SpeechMatch.Matched(lamp, SpeechAction.ON, "lamp on")))
    )

    @Test fun sendAnswers() {
        val sending = SpeechUiState.Sending("lamp", SpeechAction.TOGGLE)
        assertEquals(SpeechUiState.Sent("lamp", SpeechAction.TOGGLE), reduce(sending, SpeechEvent.SendOk))
        assertEquals(SpeechUiState.Failed("lamp", SpeechAction.TOGGLE, "ERR"), reduce(sending, SpeechEvent.SendFailed("ERR")))
    }

    @Test fun sendingIsNotInterrupted() {
        val sending = SpeechUiState.Sending("lamp", SpeechAction.TOGGLE)
        assertSame(sending, reduce(sending, SpeechEvent.Cancel))
        assertSame(sending, reduce(sending, SpeechEvent.Start))
        assertSame(sending, reduce(sending, SpeechEvent.Run("other", SpeechAction.ON)))
        assertSame(sending, reduce(sending, SpeechEvent.RecognizerError(SpeechErrorKind.RETRY)))
    }

    @Test fun answerWithoutSendingIsIgnored() {
        assertSame(SpeechUiState.Idle, reduce(SpeechUiState.Idle, SpeechEvent.SendOk))
        assertSame(SpeechUiState.Idle, reduce(SpeechUiState.Idle, SpeechEvent.SendFailed("x")))
    }

    @Test fun chipRunsAnywhere() {
        val sending = SpeechUiState.Sending("lamp", SpeechAction.TOGGLE)
        assertEquals(sending, reduce(SpeechUiState.Unavailable, SpeechEvent.Run("lamp", SpeechAction.TOGGLE)))
        assertEquals(sending, reduce(SpeechUiState.Failed("a", SpeechAction.ON, ""), SpeechEvent.Run("lamp", SpeechAction.TOGGLE)))
    }

    @Test fun errorsWhileListening() {
        assertEquals(SpeechUiState.Error(SpeechErrorKind.NETWORK), reduce(listening, SpeechEvent.RecognizerError(SpeechErrorKind.NETWORK)))
        assertEquals(SpeechUiState.Error(SpeechErrorKind.BUSY), reduce(SpeechUiState.Processing, SpeechEvent.RecognizerError(SpeechErrorKind.BUSY)))
        assertEquals(SpeechUiState.NoPermission, reduce(listening, SpeechEvent.RecognizerError(SpeechErrorKind.PERMISSION)))
    }

    @Test fun clientErrorEndsInARecoverableState() {
        val kind = SpeechErrors.classify(android.speech.SpeechRecognizer.ERROR_CLIENT)
        val state = reduce(listening, SpeechEvent.RecognizerError(kind))
        assertEquals(SpeechUiState.Error(SpeechErrorKind.RETRY), state) // Try again is visible for Error
        assertEquals(listening, reduce(state, SpeechEvent.Start))
    }

    @Test fun errorAfterCancelIsDropped() =
        assertSame(SpeechUiState.Idle, reduce(SpeechUiState.Idle, SpeechEvent.RecognizerError(SpeechErrorKind.RETRY)))

    @Test fun cancelGoesIdleWhileRecognizing() {
        assertEquals(SpeechUiState.Idle, reduce(listening, SpeechEvent.Cancel))
        assertEquals(SpeechUiState.Idle, reduce(SpeechUiState.Processing, SpeechEvent.Cancel))
    }

    @Test fun cancelKeepsTheOutcomeOnScreen() {
        val failed = SpeechUiState.Failed("lamp", SpeechAction.ON, "ERR")
        assertSame(failed, reduce(failed, SpeechEvent.Cancel))
    }

    @Test fun unavailableAndNoPermission() {
        assertEquals(SpeechUiState.Unavailable, reduce(SpeechUiState.Idle, SpeechEvent.NoRecognizer))
        assertEquals(SpeechUiState.NoPermission, reduce(SpeechUiState.Idle, SpeechEvent.NoPermission))
    }

    @Test fun capturedWhileRecognizing() {
        assertEquals(SpeechUiState.Captured("lamp", false), reduce(listening, SpeechEvent.Captured("lamp", false)))
        assertEquals(SpeechUiState.Captured("lamp", true), reduce(SpeechUiState.Processing, SpeechEvent.Captured("lamp", true)))
    }

    @Test fun capturedIgnoredOutsideRecognizing() {
        assertSame(SpeechUiState.Idle, reduce(SpeechUiState.Idle, SpeechEvent.Captured("lamp", false)))
        val sending = SpeechUiState.Sending("lamp", SpeechAction.ON)
        assertSame(sending, reduce(sending, SpeechEvent.Captured("lamp", false)))
    }

    @Test fun capturedIgnoredInOutcomeStates() {
        val error = SpeechUiState.Error(SpeechErrorKind.RETRY)
        val notUnderstood = SpeechUiState.NotUnderstood("lam", listOf(lamp))
        assertSame(error, reduce(error, SpeechEvent.Captured("lamp", false)))
        assertSame(notUnderstood, reduce(notUnderstood, SpeechEvent.Captured("lamp", false)))
    }

    @Test fun emptyCaptureIsARetry() =
        assertEquals(SpeechUiState.Error(SpeechErrorKind.RETRY), reduce(listening, SpeechEvent.Captured("", false)))

    @Test fun cancelKeepsCaptured() {
        val captured = SpeechUiState.Captured("lamp", false)
        assertSame(captured, reduce(captured, SpeechEvent.Cancel))
    }

    @Test fun startFromCapturedListens() =
        assertEquals(listening, reduce(SpeechUiState.Captured("lamp", false), SpeechEvent.Start))
}
