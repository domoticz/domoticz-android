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

    @Test fun aQuestionOnlyEverBecomesAQuestionState() {
        val reading = SpeechUiState.Reading("is it on")
        assertEquals(reading, reduce(SpeechUiState.Processing, SpeechEvent.Question(reading)))
        val answer = SpeechUiState.Answer("is it on", "Lamp: on")
        assertEquals(answer, reduce(reading, SpeechEvent.Question(answer)))
        val other = SpeechUiState.Processing
        assertEquals(listening, reduce(listening, SpeechEvent.Question(other)))
        assertEquals(reading, reduce(reading, SpeechEvent.Heard(SpeechMatch.Matched(info("lamp"), SpeechAction.ON, "lamp"))))
    }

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

    @Test fun aClaimedPhraseShowsItsRoutineAndOffersNoUndo() {
        val started = reduce(SpeechUiState.Sending("lamp", SpeechAction.ON), SpeechEvent.Routine("started", RoutineTone.BUSY))
        assertEquals(SpeechUiState.Routine("started", RoutineTone.BUSY), started)
        val done = reduce(started, SpeechEvent.Routine("done", RoutineTone.DONE))
        assertEquals(SpeechUiState.Routine("done", RoutineTone.DONE), done)
        assertSame(done, reduce(done, SpeechEvent.UndoStart))
        assertSame(listening, reduce(listening, SpeechEvent.Routine("late", RoutineTone.DONE)))
    }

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

    // built-in commands
    private val key1 = VoiceKey(VoiceTargetKind.DEVICE, 1)
    private val key2 = VoiceKey(VoiceTargetKind.GROUP, 2)
    private fun cand(key: VoiceKey, name: String) = VoiceCandidate(key, name, nl.hnogames.domoticz.ui.device.DeviceFamily.TOGGLE, null, null)
    private val notFound = SpeechMatch.NotFound("turn on lamp", listOf(lamp))
    private fun template(plan: VoicePlan) = SpeechEvent.Template(plan, notFound, "srv", "Home")
    private val runPlan = VoicePlan.Run(listOf(VoiceStep(key1, "Lamp", VoiceAction.Off)))
    private val askPlan = VoicePlan.Ask(VoiceIntent.ON, listOf(cand(key1, "Lamp"), cand(key2, "Lamps")))
    private val asking = SpeechUiState.Asking(
        "turn on lamp", VoiceIntent.ON, listOf(VoiceChoice(key1, "Lamp"), VoiceChoice(key2, "Lamps")), "srv", "Home",
    )

    @Test fun templateRunSends() {
        assertEquals(SpeechUiState.Sending("Lamp", SpeechAction.OFF), reduce(listening, template(runPlan)))
        val on = VoicePlan.Run(listOf(VoiceStep(key1, "Lamp", VoiceAction.On)))
        assertEquals(SpeechUiState.Sending("Lamp", SpeechAction.ON), reduce(SpeechUiState.Processing, template(on)))
    }

    @Test fun templateAskAsksWithTheServer() {
        assertEquals(asking, reduce(SpeechUiState.Processing, template(askPlan)))
        assertEquals(asking, reduce(listening, template(askPlan)))
    }

    @Test fun templateAskWithNoChoicesIsNotUnderstood() {
        assertEquals(
            SpeechUiState.NotUnderstood("turn on lamp", listOf(lamp)),
            reduce(listening, template(VoicePlan.Ask(VoiceIntent.ON, emptyList()))),
        )
    }

    @Test fun templateRefusedRefuses() {
        assertEquals(
            SpeechUiState.Refused("Front door", VoiceRefusal.LOCK),
            reduce(SpeechUiState.Processing, template(VoicePlan.Refused("Front door", VoiceRefusal.LOCK))),
        )
        assertEquals(
            SpeechUiState.Refused("Safe", VoiceRefusal.PROTECTED),
            reduce(listening, template(VoicePlan.Refused("Safe", VoiceRefusal.PROTECTED))),
        )
    }

    @Test fun templateNoneIsTheFallback() {
        assertEquals(SpeechUiState.NotUnderstood("turn on lamp", listOf(lamp)), reduce(listening, template(VoicePlan.None("x"))))
        val nothing = SpeechEvent.Template(VoicePlan.None(""), SpeechMatch.NotFound("", emptyList()), null, null)
        assertEquals(SpeechUiState.Error(SpeechErrorKind.RETRY), reduce(listening, nothing))
        assertEquals(SpeechUiState.Error(SpeechErrorKind.RETRY), reduce(SpeechUiState.Processing, nothing))
    }

    @Test fun templateIsIgnoredWhenNotRecognizing() {
        val sending = SpeechUiState.Sending("lamp", SpeechAction.ON)
        for (s in listOf(SpeechUiState.Idle, sending, asking, SpeechUiState.Refused("a", VoiceRefusal.LOCK), SpeechUiState.Unavailable))
            for (p in listOf(runPlan, askPlan, VoicePlan.Refused("a", VoiceRefusal.LOCK), VoicePlan.None("")))
                assertSame(s, reduce(s, template(p)))
    }

    @Test fun runSendsFromAskingAndRefused() {
        val sending = SpeechUiState.Sending("Lamp", SpeechAction.ON)
        assertEquals(sending, reduce(asking, SpeechEvent.Run("Lamp", SpeechAction.ON)))
        assertEquals(sending, reduce(SpeechUiState.Refused("a", VoiceRefusal.LOCK), SpeechEvent.Run("Lamp", SpeechAction.ON)))
    }

    @Test fun startListensFromAskingAndRefused() {
        assertEquals(listening, reduce(asking, SpeechEvent.Start))
        assertEquals(listening, reduce(SpeechUiState.Refused("a", VoiceRefusal.PROTECTED), SpeechEvent.Start))
    }

    @Test fun cancelKeepsAskingAndRefused() {
        val refused = SpeechUiState.Refused("a", VoiceRefusal.LOCK)
        assertSame(asking, reduce(asking, SpeechEvent.Cancel))
        assertSame(refused, reduce(refused, SpeechEvent.Cancel))
    }

    @Test fun askingAndRefusedAreNotChangedByLateRecognizerEvents() {
        assertSame(asking, reduce(asking, SpeechEvent.EndOfSpeech))
        assertSame(asking, reduce(asking, SpeechEvent.RecognizerError(SpeechErrorKind.RETRY)))
        assertSame(asking, reduce(asking, SpeechEvent.Heard(SpeechMatch.Matched(lamp, SpeechAction.ON, "lamp"))))
    }

    @Test fun sendAnswersOfATemplateRun() {
        val sending = reduce(listening, template(runPlan))
        assertEquals(SpeechUiState.Sent("Lamp", SpeechAction.OFF), reduce(sending, SpeechEvent.SendOk))
        assertEquals(SpeechUiState.Failed("Lamp", SpeechAction.OFF, "x"), reduce(sending, SpeechEvent.SendFailed("x")))
    }

    private val forty = VoiceValue(java.math.BigDecimal(40), VoiceUnit.PERCENT)

    @Test fun aValueStepSendsWithTheValueShown() {
        val plan = VoicePlan.Run(listOf(VoiceStep(key1, "Lamp", VoiceAction.Value(VoiceIntent.LEVEL, forty))))
        assertEquals(SpeechUiState.Sending("Lamp", SpeechAction.ON, "40 %"), reduce(SpeechUiState.Processing, template(plan)))
    }

    @Test fun aRejectedPlanIsRejected() {
        val plan = VoicePlan.Rejected("Lamp", forty, VoiceValueProblem.LEVEL_RANGE)
        assertEquals(SpeechUiState.Rejected("Lamp", forty, VoiceValueProblem.LEVEL_RANGE), reduce(SpeechUiState.Processing, template(plan)))
    }

    @Test fun anAskKeepsTheValue() {
        val plan = VoicePlan.Ask(VoiceIntent.SET, listOf(cand(key1, "Lamp"), cand(key2, "Lamps")), forty)
        val s = reduce(SpeechUiState.Processing, template(plan)) as SpeechUiState.Asking
        assertEquals(forty, s.value)
        assertEquals(VoiceIntent.SET, s.intent)
    }

    @Test fun aRunWithAValueSendsAndKeepsItToTheEnd() {
        val sending = reduce(SpeechUiState.Idle, SpeechEvent.Run("Lamp", SpeechAction.ON, "40 %"))
        assertEquals(SpeechUiState.Sending("Lamp", SpeechAction.ON, "40 %"), sending)
        assertEquals(SpeechUiState.Sent("Lamp", SpeechAction.ON, "40 %"), reduce(sending, SpeechEvent.SendOk))
        assertEquals(SpeechUiState.Failed("Lamp", SpeechAction.ON, "no", "40 %"), reduce(sending, SpeechEvent.SendFailed("no")))
    }

    // undo
    private val sending = SpeechUiState.Sending("Lamp", SpeechAction.ON, "40 %")
    private val sentUndo = SpeechUiState.Sent("Lamp", SpeechAction.ON, "40 %", 5_000L)
    private val undoSending = SpeechUiState.UndoSending("Lamp", "40 %")

    @Test fun sendingWithAnUndoAnswerKeepsTheDeadline() {
        assertEquals(sentUndo, reduce(sending, SpeechEvent.SendOkUndo(5_000L)))
        assertEquals(SpeechUiState.Sent("Lamp", SpeechAction.ON, "40 %"), reduce(sending, SpeechEvent.SendOk))
        assertEquals(SpeechUiState.Failed("Lamp", SpeechAction.ON, "x", "40 %"), reduce(sending, SpeechEvent.SendFailed("x")))
    }

    @Test fun sendOkUndoOutsideSendingIsIgnored() {
        for (s in listOf(SpeechUiState.Idle, listening, sentUndo, undoSending, asking))
            assertSame(s, reduce(s, SpeechEvent.SendOkUndo(1L)))
    }

    @Test fun undoStartsOnlyWithADeadline() {
        assertEquals(undoSending, reduce(sentUndo, SpeechEvent.UndoStart))
        val plain = SpeechUiState.Sent("Lamp", SpeechAction.ON, "40 %")
        assertSame(plain, reduce(plain, SpeechEvent.UndoStart))
        for (s in listOf(SpeechUiState.Idle, listening, asking, SpeechUiState.Failed("a", SpeechAction.ON, ""), SpeechUiState.Undone("a")))
            assertSame(s, reduce(s, SpeechEvent.UndoStart))
    }

    @Test fun undoExpiresOnlyWithADeadline() {
        assertEquals(SpeechUiState.Sent("Lamp", SpeechAction.ON, "40 %", null), reduce(sentUndo, SpeechEvent.UndoExpired))
        val plain = SpeechUiState.Sent("Lamp", SpeechAction.ON, "40 %")
        assertSame(plain, reduce(plain, SpeechEvent.UndoExpired))
        for (s in listOf(SpeechUiState.Idle, listening, asking, undoSending, SpeechUiState.Undone("a")))
            assertSame(s, reduce(s, SpeechEvent.UndoExpired))
    }

    @Test fun undoAnswers() {
        assertEquals(SpeechUiState.Undone("Lamp"), reduce(undoSending, SpeechEvent.SendOk))
        assertEquals(SpeechUiState.UndoFailed("Lamp", "why"), reduce(undoSending, SpeechEvent.SendFailed("why")))
    }

    @Test fun undoSendingIgnoresEverythingButItsAnswer() {
        val others = listOf(
            SpeechEvent.Start, SpeechEvent.EndOfSpeech, SpeechEvent.Cancel, SpeechEvent.NoRecognizer, SpeechEvent.NoPermission,
            SpeechEvent.SendOkUndo(9L), SpeechEvent.UndoStart, SpeechEvent.UndoExpired,
            SpeechEvent.Heard(SpeechMatch.NotFound("x", emptyList())), SpeechEvent.RecognizerError(SpeechErrorKind.RETRY),
            SpeechEvent.Captured("x", false), template(runPlan), SpeechEvent.Run("a", SpeechAction.ON),
        )
        for (e in others) assertSame(e.toString(), undoSending, reduce(undoSending, e))
    }

    @Test fun aSentWithAnUndoLeavesForANewStartOrRun() {
        assertEquals(listening, reduce(sentUndo, SpeechEvent.Start))
        assertEquals(SpeechUiState.Sending("b", SpeechAction.OFF), reduce(sentUndo, SpeechEvent.Run("b", SpeechAction.OFF)))
        assertSame(sentUndo, reduce(sentUndo, SpeechEvent.Cancel))
    }

    @Test fun afterAnUndoANewStartListens() {
        assertEquals(listening, reduce(SpeechUiState.Undone("Lamp"), SpeechEvent.Start))
        assertEquals(listening, reduce(SpeechUiState.UndoFailed("Lamp", "x"), SpeechEvent.Start))
    }
}
