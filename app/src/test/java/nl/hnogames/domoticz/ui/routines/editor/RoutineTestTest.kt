package nl.hnogames.domoticz.ui.routines.editor

import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.ActionRecord
import nl.hnogames.domoticz.routines.engine.ActionStatus
import nl.hnogames.domoticz.routines.engine.CheckFacts
import nl.hnogames.domoticz.routines.engine.Routine
import nl.hnogames.domoticz.routines.engine.RoutineCheck
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.routines.engine.RoutineFixtures
import nl.hnogames.domoticz.routines.engine.RoutineRunRecord
import nl.hnogames.domoticz.routines.engine.RoutineStarter
import nl.hnogames.domoticz.routines.engine.RunMode
import nl.hnogames.domoticz.routines.engine.RunRequest
import nl.hnogames.domoticz.routines.engine.RunState
import nl.hnogames.domoticz.routines.engine.RunUpdate
import nl.hnogames.domoticz.routines.engine.SensorKey
import nl.hnogames.domoticz.routines.engine.SensorReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class RoutineTestTest {
    private class State : EditorState {
        val map = HashMap<String, String?>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String?) {
            map[key] = value
        }
    }

    private class Env : RoutineTestEnv {
        var lines = emptyList<CheckLine>()
        var last: RoutineRunRecord? = null
        val started = mutableListOf<RunRequest>()
        lateinit var update: (RunUpdate) -> Unit
        lateinit var done: () -> Unit
        var stopped = 0

        override fun now() = 1_000_000L
        /** Answers the checks at once unless the test holds them back. */
        var held: MutableList<(List<CheckLine>) -> Unit>? = null
        override fun checks(routine: Routine, at: Long, done: (List<CheckLine>) -> Unit) {
            held?.add(done) ?: done(lines)
        }
        override fun lastRun(routineId: String) = last
        override fun start(routine: Routine, request: RunRequest, update: (RunUpdate) -> Unit, done: () -> Unit): () -> Unit {
            started += request
            this.update = update
            this.done = done
            return { stopped++ }
        }
    }

    private val env = Env()
    private val state = State()
    private val test = RoutineTest(state, env) {}
    private val routine = RoutineFixtures.routine()
    private val sent = ActionRecord(ActionStatus.SENT)
    private val window = RoutineCheck.TimeWindow(0, 1)

    @Test
    fun nothingIsSentBeforeRun_andADoubleTapSendsOnce() {
        test.open(routine)
        assertTrue(env.started.isEmpty())
        test.run()
        test.run()
        assertEquals(listOf(RunMode.TEST), env.started.map { it.mode })
        env.update(RunUpdate.Action(0, sent, 1))
        env.update(RunUpdate.Finished(listOf(sent)))
        env.done()
        assertEquals(TestPhase.FINISHED, test.view!!.phase)
        assertEquals(sent, test.view!!.actions[0].result)
        test.run()
        assertEquals(1, env.started.size)
    }

    @Test
    fun aReorderedDraft_neverShowsTheResultsOfTheOldOrder() {
        val two = routine.copy(actions = listOf(routine.actions[0], routine.actions[0].copy(idx = 6, name = "Fan")))
        test.open(two)
        test.run()
        env.update(RunUpdate.Finished(listOf(sent, sent)))
        env.done()
        // closing is not needed for the next open to start afresh
        test.open(two.copy(actions = two.actions.reversed()))
        assertEquals(listOf(6, 5), test.view!!.actions.map { it.action.idx })
        assertTrue(test.view!!.actions.all { it.result == null })
    }

    @Test
    fun blockingChecks_meanRunAnyway() {
        env.lines = listOf(CheckLine(window, CheckStatus.UNREADABLE))
        test.open(routine)
        assertTrue(test.view!!.anyway)
        test.run()
        assertEquals(RunMode.TEST_WITHOUT_CHECKS, env.started.single().mode)
    }

    @Test
    fun checksThatStartToBlock_sendNothingAndAskAgain() {
        test.open(routine)
        test.run()
        env.lines = listOf(CheckLine(window, CheckStatus.BLOCKS))
        env.update(RunUpdate.ChecksBlocked(false))
        env.done()
        assertEquals(TestPhase.READY, test.view!!.phase)
        assertEquals(TestBlock.AT_START, test.view!!.block)
        assertTrue(test.view!!.anyway)
        assertEquals(1, env.started.size)
    }

    @Test
    fun theEventIsAskedOnlyWhenTheStartersDiffer() {
        test.open(routine)
        assertEquals(1, test.view!!.choices.size)
        test.close()
        val wifi = listOf(StarterEvent.CONNECT, StarterEvent.DISCONNECT).map { RoutineStarter(StarterKind.WIFI, "home", it) }
        test.open(routine.copy(starters = wifi))
        test.choose(1)
        test.run()
        assertEquals(StarterEvent.DISCONNECT, env.started.single().event)
        assertEquals(StarterKind.WIFI, env.started.single().kind)
    }

    @Test
    fun aRecentRunOfTheRoutine_disablesRun() {
        env.last = RoutineRunRecord("w", 999_000L, StarterEvent.FIRE, RunState.RUNNING)
        test.open(routine)
        assertFalse(test.view!!.canRun)
        test.run()
        assertTrue(env.started.isEmpty())
        assertFalse(RoutineTest.running(env.last, 999_000L + RoutineTest.RECENT_MS))
        assertFalse(RoutineTest.running(env.last!!.copy(state = RunState.DONE), 1_000_000L))
    }

    @Test
    fun aRunThatStartsWhileTheSheetIsOpen_isSeenAtTheTap() {
        test.open(routine)
        env.last = RoutineRunRecord("w", 999_000L, StarterEvent.FIRE, RunState.RUNNING)
        test.run()
        assertTrue(env.started.isEmpty())
        assertTrue(test.view!!.busy)
    }

    @Test
    fun aRunRefusedBecauseRoutinesArePaused_saysSo() {
        test.open(routine)
        test.run()
        env.update(RunUpdate.Paused)
        env.done()
        assertEquals(TestPhase.FINISHED, test.view!!.phase)
        assertEquals(TestBlock.PAUSED, test.view!!.block)
    }

    @Test
    fun closingMidRun_stopsAndKeepsTheRunUntilItEnds() {
        test.open(routine)
        test.run()
        test.close()
        assertEquals(1, env.stopped)
        assertTrue(test.view!!.stopping)
        test.open(routine)
        test.run()
        assertEquals(1, env.started.size)
        env.update(RunUpdate.Finished(listOf(ActionRecord(ActionStatus.NOT_STARTED))))
        env.done()
        assertEquals(TestPhase.FINISHED, test.view!!.phase)
        test.close()
        assertNull(test.view)
    }

    @Test
    fun aProcessThatDiedMidRun_saysSoAndSendsNothing() {
        test.open(routine)
        test.run()
        val again = RoutineTest(state, env) {}
        assertEquals(TestPhase.INTERRUPTED, again.view!!.phase)
        again.open(routine)
        again.run()
        assertEquals(TestPhase.INTERRUPTED, again.view!!.phase)
        assertEquals(1, env.started.size)
        again.close()
        again.open(routine)
        assertEquals(TestPhase.READY, again.view!!.phase)
    }

    @Test
    fun theChosenEventSurvivesTheProcessAndIsForgottenOnClose() {
        val two = routine.copy(
            starters = listOf(
                RoutineStarter(StarterKind.WIFI, "home", StarterEvent.CONNECT),
                RoutineStarter(StarterKind.WIFI, "home", StarterEvent.DISCONNECT),
            ),
        )
        test.open(two)
        test.choose(1)
        val again = RoutineTest(state, env) {}
        again.open(two)
        assertEquals(1, again.view!!.chosen)
        again.close()
        again.open(two)
        assertEquals(0, again.view!!.chosen)
    }

    @Test
    fun nothingCanRunWhileTheChecksAreRead_andAnOlderAnswerIsDropped() {
        val held = mutableListOf<(List<CheckLine>) -> Unit>().also { env.held = it }
        val checked = routine.copy(checks = listOf(window))
        test.open(checked)
        assertEquals(listOf(CheckStatus.READING), test.view!!.checks.map { it.status })
        test.run()
        assertTrue(env.started.isEmpty())
        test.close()
        test.open(checked)
        held[0](listOf(CheckLine(window, CheckStatus.PASSES)))
        assertFalse(test.view!!.canRun)
        held[1](listOf(CheckLine(window, CheckStatus.BLOCKS)))
        assertTrue(test.view!!.canRun)
        assertTrue(test.view!!.anyway)
    }

    @Test
    fun checkLines_giveTheValueASensorWasJudgedOn() {
        val sensor = RoutineCheck.SensorRange(3, "Hall", "Temp", 5.0, 15.0)
        val reading = SensorReading(19.5, Instant.ofEpochMilli(0), "Hall", "°C")
        fun line(name: String) = RoutineTest.checkLines(
            listOf(sensor), 1_000L, ZoneId.of("UTC"),
            { CheckFacts(sensors = mapOf(SensorKey(3, "Temp") to reading.copy(name = name))) }, Locale.US,
        ).single()
        assertEquals(CheckLine(sensor, CheckStatus.BLOCKS, reading), line("Hall"))
        // another device's value is not shown under this name
        assertEquals(CheckLine(sensor, CheckStatus.UNREADABLE), line("Shed"))
    }

    @Test
    fun checkLines_tellPassBlockUnreadableAndNotChecked() {
        val zone = ZoneId.of("UTC")
        val sensor = RoutineCheck.SensorRange(3, "Hall", "Temp", null, 20.0)
        fun statuses(vararg checks: RoutineCheck) =
            RoutineTest.checkLines(checks.toList(), 12 * 3_600_000L, zone, { CheckFacts() }, Locale.US).map { it.status }
        // noon on a Thursday
        assertEquals(
            listOf(CheckStatus.PASSES, CheckStatus.UNREADABLE),
            statuses(RoutineCheck.Weekdays(setOf(4)), sensor),
        )
        assertEquals(
            listOf(CheckStatus.BLOCKS, CheckStatus.NOT_CHECKED, CheckStatus.NOT_CHECKED),
            statuses(window, sensor, RoutineCheck.Night(0, 0)),
        )
    }

    @Test
    fun aVoicePhraseIsTriedWithOnOffAndNoWord_whenAnActionFollowsIt() {
        val said = listOf(RoutineStarter(StarterKind.SPEECH, "lamp", StarterEvent.FIRE))
        test.open(routine.copy(starters = said))
        assertEquals(1, test.view!!.choices.size)
        test.close()
        val follow = routine.actions[0].copy(command = RoutineCommand.FOLLOW_TRIGGER)
        test.open(routine.copy(starters = said, actions = listOf(follow)))
        assertEquals(
            listOf(SpeechAction.TOGGLE, SpeechAction.ON, SpeechAction.OFF),
            test.view!!.choices.map { it.spoken },
        )
        test.choose(2)
        test.run()
        assertEquals(SpeechAction.OFF, env.started.single().spoken)
    }
}
