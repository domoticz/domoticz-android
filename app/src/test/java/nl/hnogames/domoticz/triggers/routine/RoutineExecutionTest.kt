package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.run.RunScheduler
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale

class RoutineExecutionTest {
    private class MapStore : RoutineRunStore {
        val map = HashMap<String, String>()
        var fail = false
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String): Boolean {
            if (fail) return false
            map[key] = value
            return true
        }
    }

    private val store = MapStore()
    private val log = RoutineRunLog(store)
    private val routines = HashMap<String, Routine>()
    private var kindOn = true
    private var time = 1_000_000L
    private val notices = mutableListOf<RoutineNotice>()
    private val sent = mutableListOf<Int>()
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private var answer: (RoutineAction) -> ActionAnswer? = { ActionAnswer(TriggerOutcome.SENT) }
    private var finished = 0

    private val execution = RoutineExecution(
        log = log,
        find = { routines[it] },
        kindEnabled = { kindOn },
        facts = { CheckFacts() },
        port = { _, _, action, _, done ->
            sent += action.idx
            answer(action)?.let(done)
        },
        notify = { notices += it },
        scheduler = RunScheduler { delay, task ->
            val timer = delay to task
            timers += timer
            return@RunScheduler { timers.remove(timer); Unit }
        },
        now = { time },
        clock = { time },
        zone = ZoneOffset.UTC,
        locale = Locale.US,
    )

    private fun action(idx: Int, scene: Boolean = false) = RoutineAction(idx, "Lamp", scene, RoutineCommand.ON)

    private fun add(vararg actions: RoutineAction = arrayOf(action(5)), edit: (Routine) -> Routine = { it }) {
        routines["r1"] = edit(RoutineFixtures.routine("r1").copy(actions = actions.toList()))
    }

    private var works = 0

    private fun run(
        event: TriggerEvent = TriggerEvent.FIRE, eventTime: Long = time, workId: String = "w${works++}",
    ) = execution.start(RunRequest("r1", TriggerKind.NFC, event, eventTime, workId)) { finished++ }

    private fun statuses() = log.last("r1")!!.actions.map { it.status }

    @Test
    fun runsTheActions_andRecordsThem() {
        add(action(5), action(6))
        run()
        assertEquals(listOf(5, 6), sent)
        assertEquals(RunState.DONE, log.last("r1")!!.state)
        assertEquals(listOf(ActionStatus.SENT, ActionStatus.SENT), statuses())
        assertEquals(listOf(RoutineNotice.Succeeded(routines.getValue("r1"), TriggerKind.NFC)), notices)
        assertEquals(1, finished)
    }

    @Test
    fun aRunThatSentNothing_reportsNoSuccess() {
        add(action(5, scene = true))
        answer = { ActionAnswer(TriggerOutcome.NOTHING_TO_SEND) }
        run()
        assertEquals(listOf(ActionStatus.ALREADY), statuses())
        assertEquals(emptyList<RoutineNotice>(), notices)
        assertEquals(1, finished)
    }

    @Test
    fun disabledRoutine_masterSwitchOff_andOldEvent_sendNothing() {
        add { it.copy(enabled = false) }
        run()
        add()
        kindOn = false
        run()
        kindOn = true
        run(eventTime = time - RoutineExecution.MAX_AGE_MS - 1)
        assertEquals(emptyList<Int>(), sent)
        assertEquals(emptyList<RoutineNotice>(), notices)
        assertEquals(3, finished)
    }

    @Test
    fun aStopBeforeTheStart_sendsNothing() {
        add(action(5), action(6))
        execution.stop()
        run()
        assertEquals(emptyList<Int>(), sent)
        assertEquals(listOf(ActionStatus.NOT_STARTED, ActionStatus.NOT_STARTED), statuses())
        assertEquals(1, finished)
    }

    @Test
    fun aRepeatedScan_isDropped_untilThreeSecondsPassed() {
        add()
        run()
        time += 2_999
        run()
        assertEquals(1, sent.size)
        time += 1
        run()
        assertEquals(2, sent.size)
    }

    @Test
    fun aStoredTimeInTheFuture_isNotARepeat() {
        add()
        run()
        // the clock is set back
        time -= 3_600_000
        run()
        assertEquals(2, sent.size)
    }

    @Test
    fun arriveThenLeave_isNotARepeat_butASecondLeaveIs() {
        add()
        run(TriggerEvent.ENTER)
        time += 1_000
        run(TriggerEvent.EXIT)
        time += 59_000
        run(TriggerEvent.EXIT)
        assertEquals(2, sent.size)
        time += 1_000
        run(TriggerEvent.EXIT)
        assertEquals(3, sent.size)
    }

    @Test
    fun aRunTheProcessDiedIn_isRecordedAsInterrupted_andNotSentAgain() {
        add(action(5), action(6))
        answer = { if (it.idx == 5) ActionAnswer(TriggerOutcome.SENT) else null }
        run(workId = "same")
        sent.clear()
        run(workId = "same")
        assertEquals(emptyList<Int>(), sent)
        assertEquals(RunState.INTERRUPTED, log.last("r1")!!.state)
        assertEquals(listOf(ActionStatus.SENT), statuses())
        assertEquals(listOf(RoutineNotice.Interrupted(routines.getValue("r1"))), notices)
    }

    @Test
    fun withoutTheMarkerOnDisk_nothingIsSent() {
        add()
        store.fail = true
        run()
        assertEquals(emptyList<Int>(), sent)
        assertEquals(listOf(RoutineNotice.NotStarted(routines.getValue("r1"))), notices)
    }

    @Test
    fun aCheckThatCannotBeRead_blocksAndTells() {
        add { it.copy(checks = listOf(RoutineCheck.Night())) }
        run()
        assertEquals(emptyList<Int>(), sent)
        assertEquals(RunState.CHECKS_UNREADABLE, log.last("r1")!!.state)
        assertEquals(listOf(RoutineNotice.ChecksUnreadable(routines.getValue("r1"))), notices)
    }

    @Test
    fun aCheckThatDoesNotMatch_blocksQuietly() {
        // the event is at 00:16 UTC
        add { it.copy(checks = listOf(RoutineCheck.TimeWindow(600, 660))) }
        run()
        assertEquals(emptyList<Int>(), sent)
        assertEquals(RunState.CHECKS_NOT_MATCHED, log.last("r1")!!.state)
        assertEquals(emptyList<RoutineNotice>(), notices)
    }

    @Test
    fun aMissingDevice_isRefusedAsMissing_andTheRunGoesOn() {
        add(action(5), action(6, scene = true), action(7))
        answer = {
            if (it.idx == 7) ActionAnswer(TriggerOutcome.SENT)
            else ActionAnswer(TriggerOutcome.FAILED, deviceMissing = true, planned = false)
        }
        run()
        assertEquals(listOf(5, 6, 7), sent)
        assertEquals(
            listOf("MISSING", "MISSING", null), log.last("r1")!!.actions.map { it.reason }
        )
        assertEquals(listOf(RoutineNotice.Failed(routines.getValue("r1"), 2)), notices)
    }

    @Test
    fun theFirstLookup_isTriedOnceMore() {
        add()
        answer = { ActionAnswer(TriggerOutcome.FAILED, planned = false) }
        run()
        timers.single { it.first == RoutineExecution.RETRY_WAIT_MS }.second()
        assertEquals(listOf(5, 5), sent)
        assertEquals(listOf(ActionStatus.NO_ANSWER), statuses())
    }

    @Test
    fun aSend_isNeverTriedAgain_andTwoWithoutAnswerEndTheRun() {
        add(action(5), action(6), action(7))
        answer = { ActionAnswer(TriggerOutcome.FAILED) }
        run()
        assertEquals(listOf(5, 6), sent)
        assertEquals(listOf(ActionStatus.NO_ANSWER, ActionStatus.NO_ANSWER, ActionStatus.NOT_STARTED), statuses())
        assertEquals(listOf(RoutineNotice.Failed(routines.getValue("r1"), 3)), notices)
    }

    @Test
    fun theUnknownNotice_isRateLimited() {
        // one that could not be shown does not count as told
        assertEquals(false, log.takeUnknownNotice(time) { false })
        assertEquals(true, log.takeUnknownNotice(time) { true })
        assertEquals(false, log.takeUnknownNotice(time + RoutineRunLog.UNKNOWN_NOTICE_EVERY_MS - 1) { true })
        assertEquals(true, log.takeUnknownNotice(time + RoutineRunLog.UNKNOWN_NOTICE_EVERY_MS) { true })
    }
}
