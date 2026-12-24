package nl.hnogames.domoticz.speech

import com.google.gson.JsonObject
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.routine.Observed
import nl.hnogames.domoticz.triggers.routine.StarterMatch
import nl.hnogames.domoticz.speech.RoutineVoice.Status
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.routine.AcceptedRun
import nl.hnogames.domoticz.triggers.routine.ActionRecord
import nl.hnogames.domoticz.triggers.routine.ActionStatus
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.FakeRoutinePrefs
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures
import nl.hnogames.domoticz.triggers.routine.RoutinePhrases
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import java.util.Locale
import nl.hnogames.domoticz.triggers.routine.QueuedRun
import nl.hnogames.domoticz.triggers.routine.RoutineRunRecord
import nl.hnogames.domoticz.triggers.routine.RunDirection
import nl.hnogames.domoticz.triggers.routine.RunState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutineVoiceTest {
    private fun record(state: RunState, time: Long = 100_000L, vararg actions: ActionStatus) =
        RoutineRunRecord("w", time, TriggerEvent.FIRE, state, actions.map { ActionRecord(it) })

    @Test fun anEventThatTheRunWillDropIsSaidAtOnce() {
        assertEquals(Status.STARTED, RoutineVoice.atStart(100_000L, null, null))
        assertEquals(Status.REPEATED, RoutineVoice.atStart(100_000L, AcceptedRun(RunDirection.SCAN, 98_000L), null))
        assertEquals(Status.STARTED, RoutineVoice.atStart(100_000L, AcceptedRun(RunDirection.SCAN, 97_000L), null))
        assertEquals(Status.BUSY, RoutineVoice.atStart(100_000L, null, record(RunState.RUNNING, 90_000L)))
        // a run that died long ago does not hold the next event
        assertEquals(Status.STARTED, RoutineVoice.atStart(1_000_000L, null, record(RunState.RUNNING, 90_000L)))
    }

    private val normalize = SpeechMatcher("on", "off", Locale.US)::normalize

    private fun spoken(id: String, enabled: Boolean, phrase: String, alias: String, starterOn: Boolean = true) =
        RoutineFixtures.routine(id).copy(
            enabled = enabled,
            triggers = listOf(
                RoutineTrigger(
                    TriggerKind.SPEECH, phrase, TriggerEvent.FIRE, enabled = starterOn, name = id,
                    data = JsonObject().apply {
                        addProperty("phrase", phrase)
                        addProperty("alias", alias)
                    },
                )
            ),
        )

    @Test fun offAliasSaysOff() {
        val off = spoken("a", false, "lights", "lamp")
        val starterOff = spoken("b", true, "fan", "lamp", starterOn = false)
        val other = spoken("c", false, "door", "gate")
        val all = listOf(off, starterOff, other)
        assertEquals(listOf(off, starterOff), RoutineVoice.off(all, "lamp", true, normalize))
        // with the trigger lists only the stored phrase of a routine that is off counts
        assertEquals(emptyList<Any>(), RoutineVoice.off(all, "lamp", false, normalize))
        assertEquals(listOf(off), RoutineVoice.off(all, "lights", false, normalize))
    }

    @Test fun switchedOffRoutineDoesNotHideAnother() {
        val all = listOf(spoken("a", false, "lights", "lamp"), spoken("b", true, "kitchen", "lamp"))
        val hits = StarterMatch.hits(all, Observed.Speech("lamp"), TriggerEvent.FIRE, normalize)
        assertEquals(listOf("b"), hits.map { it.routineId })
    }

    @Test fun onlyAFinishedRunOfThisEventIsAnOutcome() {
        assertNull(RoutineVoice.result(100_000L, null))
        assertNull(RoutineVoice.result(100_000L, record(RunState.DONE, 99_999L)))
        assertNull(RoutineVoice.result(100_000L, record(RunState.RUNNING)))
        assertEquals(Status.DONE, RoutineVoice.result(100_000L, record(RunState.DONE, 100_000L, ActionStatus.SENT, ActionStatus.ALREADY)))
        for (bad in listOf(ActionStatus.REFUSED, ActionStatus.NO_ANSWER, ActionStatus.SERVER_MISSING, ActionStatus.NOT_STARTED))
            assertEquals(Status.FAILED, RoutineVoice.result(100_000L, record(RunState.DONE, 100_000L, ActionStatus.SENT, bad)))
        assertEquals(Status.NOT_MATCHED, RoutineVoice.result(100_000L, record(RunState.CHECKS_NOT_MATCHED)))
        assertEquals(Status.UNREADABLE, RoutineVoice.result(100_000L, record(RunState.CHECKS_UNREADABLE)))
        assertEquals(Status.INTERRUPTED, RoutineVoice.result(100_000L, record(RunState.INTERRUPTED)))
    }

    @Test fun aLateRunIsNeverCalledDone() {
        assertEquals(Status.STILL_RUNNING, RoutineVoice.late(100_000L, record(RunState.RUNNING)))
        assertEquals(Status.NO_RESULT, RoutineVoice.late(100_000L, record(RunState.DONE, 1L)))
        assertEquals(Status.NO_RESULT, RoutineVoice.late(100_000L, null))
    }

    @Test fun theMarkOfSeveralRoutines() {
        assertEquals(RoutineTone.BUSY, RoutineVoice.tone(listOf(Status.DONE, Status.STARTED)))
        assertEquals(RoutineTone.DONE, RoutineVoice.tone(listOf(Status.DONE, Status.STILL_RUNNING)))
        assertEquals(RoutineTone.PROBLEM, RoutineVoice.tone(listOf(Status.DONE, Status.FAILED)))
    }

    @Test fun anotherSpokenWordIsNotARepeat() {
        val on = AcceptedRun(RunDirection.SCAN, 98_000L, SpeechAction.ON)
        assertEquals(Status.REPEATED, RoutineVoice.atStart(100_000L, on, null, SpeechAction.ON))
        assertEquals(Status.STARTED, RoutineVoice.atStart(100_000L, on, null, SpeechAction.OFF))
        val running = record(RunState.RUNNING, 99_000L).copy(spoken = SpeechAction.ON)
        assertEquals(Status.BUSY, RoutineVoice.atStart(100_000L, null, running, SpeechAction.ON))
        assertEquals(Status.STARTED, RoutineVoice.atStart(100_000L, null, running, SpeechAction.OFF))
    }

    @Test fun aWordStillQueuedInBetweenIsNotARepeat() {
        val on = AcceptedRun(RunDirection.SCAN, 98_000L, SpeechAction.ON)
        val off = QueuedRun(RunDirection.SCAN, 1, 99_000L, SpeechAction.OFF)
        assertEquals(Status.STARTED, RoutineVoice.atStart(100_000L, on, null, SpeechAction.ON, off))
        val running = record(RunState.RUNNING, 98_000L).copy(spoken = SpeechAction.ON)
        assertEquals(Status.STARTED, RoutineVoice.atStart(100_000L, on, running, SpeechAction.ON, off))
        // the same word waiting, or one already admitted: as before
        assertEquals(Status.REPEATED, RoutineVoice.atStart(100_000L, on, null, SpeechAction.ON, off.copy(spoken = SpeechAction.ON)))
        assertEquals(Status.REPEATED, RoutineVoice.atStart(100_000L, on, null, SpeechAction.ON, off.copy(eventTime = 97_000L)))
    }

    @Test fun severalRunOnlyWhileTheStoredRoutinesStillSayTheSame() {
        val store = RoutineStore(FakeRoutinePrefs())
        val routine = RoutineFixtures.routine("r1").copy(
            triggers = listOf(RoutineTrigger(TriggerKind.SPEECH, "movie time", TriggerEvent.FIRE)),
        )
        store.save(routine)
        val lone = RoutinePhrases.lone(store, Locale.ROOT).single()
        val step = VoiceStep(VoiceKey(VoiceTargetKind.DEVICE, 5), "Lamp", VoiceAction.On)
        val several = SpeechUiState.Several(
            "movie time and", emptyList(), listOf(VoiceMultiStep(step, routine = lone)), 0, "s1", "Home",
        )
        assertEquals(SpeechEvent.RunSeveral, severalTapped(several, RoutinePhrases.lone(store, Locale.ROOT)))
        store.setEnabled("r1", false)
        assertEquals(
            SpeechEvent.SeveralRefused("Lamp", VoiceSplitProblem.CHANGED),
            severalTapped(several, RoutinePhrases.lone(store, Locale.ROOT)),
        )
    }

    @Test
    fun unreadableConditionsThatCannotBeNamedAreNotCalledUnmet() {
        assertEquals(R.string.speech_routine_conditions_unread, RoutineVoice.withoutChecks(RoutineVoice.Status.UNREADABLE))
        assertEquals(R.string.speech_routine_not_checked, RoutineVoice.withoutChecks(RoutineVoice.Status.NOT_MATCHED))
    }
}
