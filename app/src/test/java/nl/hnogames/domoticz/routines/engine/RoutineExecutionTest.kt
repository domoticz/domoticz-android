package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.RunOutcome
import nl.hnogames.domoticz.routines.run.RunScheduler
import nl.hnogames.domoticz.speech.VoiceSetpointBounds
import nl.hnogames.domoticz.routines.SceneBlock
import nl.hnogames.domoticz.routines.SceneMemberGuard
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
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
    private var paused = false
    private var time = 1_000_000L
    private val notices = mutableListOf<RoutineNotice>()
    private val sent = mutableListOf<Int>()
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private var answer: (RoutineAction) -> ActionAnswer? = { ActionAnswer(RunOutcome.SENT) }
    private var finished = 0
    private val reads = mutableListOf<Pair<String?, FactsNeeded>>()
    private var factsAnswer: ((CheckFacts) -> Unit) -> Unit = { it(CheckFacts()) }
    private val updates = mutableListOf<RunUpdate>()

    private var reloads = 0

    private var execution = newExecution()

    /** An execution that was stopped stays stopped, like the one a worker makes for its single run. */
    private fun newExecution() = RoutineExecution(
        log = log,
        find = { routines[it] },
        kindEnabled = { kindOn },
        facts = { routine, needed, done ->
            reads += routine.serverId to needed
            factsAnswer(done)
        },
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
        progress = { updates += it },
        reloadWidgets = { reloads++ },
        paused = { paused },
    )

    private fun action(idx: Int, scene: Boolean = false) = RoutineAction(idx, "Lamp", scene, RoutineCommand.ON)

    private fun add(vararg actions: RoutineAction = arrayOf(action(5)), edit: (Routine) -> Routine = { it }) {
        routines["r1"] = edit(RoutineFixtures.routine("r1").copy(actions = actions.toList()))
    }

    private var works = 0

    private fun run(
        event: StarterEvent = StarterEvent.FIRE, eventTime: Long = time, workId: String = "w${works++}",
        mode: RunMode = RunMode.EVENT,
    ) = execution.start(RunRequest("r1", StarterKind.NFC, event, eventTime, workId, mode)) { finished++ }

    @Test
    fun aStarterSwitchedOffAfterTheDispatch_doesNotRun() {
        val from = StarterRef(StarterKind.NFC, "tag-a", StarterEvent.FIRE)
        fun start(vararg starters: StarterRef) = execution.start(
            RunRequest("r1", StarterKind.NFC, StarterEvent.FIRE, time, "w${works++}", starters = starters.toList()),
        ) { finished++ }
        add { it.copy(starters = listOf(it.starters.single().copy(enabled = false),
            RoutineStarter(StarterKind.NFC, "tag-b", StarterEvent.FIRE))) }
        start(from)
        assertEquals(emptyList<Int>(), sent)
        // a later event from another starter was handed to this run
        start(from, from.copy(source = "tag-b"))
        assertEquals(listOf(5), sent)
    }

    private fun tested() = updates.filterIsInstance<RunUpdate.Finished>().single().actions.map { it.status }

    /** 00:00 to 00:17, which holds the start [time] of 00:16:40 and not half a minute later. */
    private val window = RoutineCheck.TimeWindow(0, 17)

    @Test
    fun testModes_sendNothingWhilePaused() {
        add()
        paused = true
        for (mode in listOf(RunMode.TEST, RunMode.TEST_WITHOUT_CHECKS)) run(mode = mode)
        assertEquals(emptyList<Int>(), sent)
        assertEquals(listOf(RunUpdate.Paused, RunUpdate.Paused), updates)
        assertEquals(2, finished)
    }

    @Test
    fun testModes_skipTheSwitchesAndAge_andLeaveLogDebounceAndNotificationsAlone() {
        add { it.copy(enabled = false) }
        kindOn = false
        for (mode in listOf(RunMode.TEST, RunMode.TEST_WITHOUT_CHECKS)) {
            run(eventTime = time - RoutineExecution.MAX_AGE_MS - 1, mode = mode)
        }
        assertEquals(listOf(5, 5), sent)
        assertEquals(2, updates.filterIsInstance<RunUpdate.Finished>().size)
        assertEquals(emptyMap<String, String>(), store.map)
        assertEquals(emptyList<RoutineNotice>(), notices)
        assertEquals(2, finished)
        // no debounce was noted, so a real event right after runs
        add()
        kindOn = true
        run()
        assertEquals(listOf(5, 5, 5), sent)
    }

    @Test
    fun theRunNotesWhichChecksStoppedIt() {
        add { it.copy(checks = listOf(window, RoutineCheck.TimeWindow(100, 200))) }
        run()
        assertEquals(RunState.CHECKS_NOT_MATCHED, log.last("r1")?.state)
        assertEquals(listOf(1), log.last("r1")?.blocked)
        assertEquals(listOf(1), RoutineRunLog(store).last("r1")?.blocked)
    }

    @Test
    fun aTest_stopsWhenACheckBlocks_alsoBetweenActions() {
        add(action(5), action(6)) { it.copy(checks = listOf(window)) }
        answer = { time += 30_000L; ActionAnswer(RunOutcome.SENT) }
        run(mode = RunMode.TEST)
        assertEquals(listOf(5), sent)
        assertEquals(listOf(ActionStatus.SENT, ActionStatus.NOT_STARTED), tested())
        assertEquals(listOf(RunUpdate.ChecksBlocked(false)), updates.filterIsInstance<RunUpdate.ChecksBlocked>())
        assertEquals(1, finished)

        updates.clear()
        run(mode = RunMode.TEST)
        assertEquals(listOf(5), sent)
        assertEquals(listOf(RunUpdate.ChecksBlocked(false)), updates)

        execution = newExecution()
        run(mode = RunMode.TEST_WITHOUT_CHECKS)
        assertEquals(listOf(5, 5, 6), sent)
    }

    @Test
    fun aTestWithoutChecks_stillRefusesWhatMayNotBeSent() {
        val lock = DeviceFixtures.device(switchTypeVal = 19)
        val protected = DeviceFixtures.device { put("Protected", true) }
        val mapper = DeviceUiMapper(MapperConfig(tempSign = "C"), DeviceFixtures.FakeLabels)
        fun planned(action: RoutineAction, device: DevicesInfo) = RoutineActionPlanner.plan(
            action, StarterKind.NFC, StarterEvent.FIRE, device, mapper, VoiceSetpointBounds(10.0, 30.0), Locale.ENGLISH,
            DeviceFixtures.FakeLabels,
        ).let { ActionAnswer(RunOutcome.FAILED, refusal = (it as RoutinePlan.Refused).reason) }
        answer = { a ->
            when (a.idx) {
                1 -> planned(a, lock)
                2 -> planned(a, protected)
                else -> {
                    assertEquals(SceneBlock.GUARDED, SceneMemberGuard.refusal(listOf(lock.idx), listOf(lock)))
                    ActionAnswer(RunOutcome.FAILED, refusal = RoutineRefusal.MEMBER_GUARDED)
                }
            }
        }
        add(action(1), action(2), action(3, scene = true))
        run(mode = RunMode.TEST_WITHOUT_CHECKS)
        assertEquals(listOf(ActionStatus.REFUSED, ActionStatus.REFUSED, ActionStatus.REFUSED), tested())
    }

    private fun statuses() = log.last("r1")!!.actions.map { it.status }

    @Test
    fun runsTheActions_andRecordsThem() {
        add(action(5), action(6))
        run()
        assertEquals(listOf(5, 6), sent)
        assertEquals(RunState.DONE, log.last("r1")!!.state)
        assertEquals(listOf(ActionStatus.SENT, ActionStatus.SENT), statuses())
        assertEquals(listOf(RoutineNotice.Succeeded(routines.getValue("r1"), StarterKind.NFC)), notices)
        assertEquals(1, finished)
    }

    @Test
    fun aRunThatSentNothing_reportsNoSuccess() {
        add(action(5, scene = true))
        answer = { ActionAnswer(RunOutcome.NOTHING_TO_SEND) }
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
        assertEquals(listOf(RoutineNotice.TooOld(routines.getValue("r1"))), notices)
        assertEquals(3, finished)
    }

    @Test
    fun oldRepeatsThatWaitedTogether_areToldOnce() {
        add(action(5))
        val old = time - RoutineExecution.MAX_AGE_MS - 10_000
        run(eventTime = old)
        run(eventTime = old + 1_000)
        assertEquals(listOf(RoutineNotice.TooOld(routines.getValue("r1"))), notices)
        // a later event is another one, and an earlier drop holds nothing back
        run(eventTime = old + 5_000)
        assertEquals(2, notices.size)
        assertEquals(emptyList<Int>(), sent)
    }

    @Test
    fun anOldRepeatOfARunThatWasAccepted_isNotToldAsTooOld() {
        add(action(5))
        val first = time
        run(eventTime = first)
        notices.clear()
        time += RoutineExecution.MAX_AGE_MS + 1_000
        run(eventTime = first + 500)
        assertEquals(emptyList<RoutineNotice>(), notices)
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
        run(StarterEvent.ENTER)
        time += 1_000
        run(StarterEvent.EXIT)
        time += 59_000
        run(StarterEvent.EXIT)
        assertEquals(2, sent.size)
        time += 1_000
        run(StarterEvent.EXIT)
        assertEquals(3, sent.size)
    }

    @Test
    fun aRunTheProcessDiedIn_isRecordedAsInterrupted_andNotSentAgain() {
        add(action(5), action(6))
        answer = { if (it.idx == 5) ActionAnswer(RunOutcome.SENT) else null }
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
        val routine = routines.getValue("r1")
        assertEquals(listOf(RoutineNotice.ChecksUnreadable(routine, routine.checks)), notices)
    }

    private val warm = RoutineCheck.SensorRange(7, "Room", "Temp", min = 10.0, max = null)

    @Test
    fun anUnreadableCheckIsToldAlsoWhenAnotherDoesNotMatch() {
        factsAnswer = { it(room(5.0)) }
        add { it.copy(checks = listOf(warm, RoutineCheck.Night())) }
        run()
        assertEquals(emptyList<Int>(), sent)
        assertEquals(RunState.CHECKS_UNREADABLE, log.last("r1")!!.state)
        val routine = routines.getValue("r1")
        assertEquals(listOf(RoutineNotice.ChecksUnreadable(routine, listOf(RoutineCheck.Night()))), notices)
    }

    @Test
    fun nothingIsToldWhenATimeCheckBlocksBeforeAnythingIsRead() {
        add { it.copy(checks = listOf(RoutineCheck.TimeWindow(0, 10), RoutineCheck.Weekdays(emptySet()))) }
        run()
        assertEquals(RunState.CHECKS_NOT_MATCHED, log.last("r1")!!.state)
        assertEquals(emptyList<RoutineNotice>(), notices)
        assertEquals(emptyList<Pair<String?, FactsNeeded>>(), reads.filter { it.second != FactsNeeded.NOTHING })
    }

    private fun room(value: Double) =
        CheckFacts(sensors = mapOf(SensorKey(7, "Temp") to SensorReading(value, Instant.ofEpochMilli(time), "Room")))

    @Test
    fun theActionsWaitForTheAnswerForTheChecks() {
        var answer: (CheckFacts) -> Unit = {}
        factsAnswer = { answer = it }
        add(action(5), action(6)) { it.copy(serverId = "s1", checks = listOf(warm, warm.copy(max = 30.0))) }
        run()
        assertEquals(emptyList<Int>(), sent)
        assertEquals(0, finished)
        answer(room(20.0))
        assertEquals(listOf(5, 6), sent)
        assertEquals(1, finished)
        assertEquals(listOf("s1" to FactsNeeded(false, listOf(SensorKey(7, "Temp")))), reads)
    }

    @Test
    fun noAnswerForTheChecksInTime_blocks_andALateAnswerDoesNothing() {
        var answer: (CheckFacts) -> Unit = {}
        factsAnswer = { answer = it }
        add { it.copy(checks = listOf(warm)) }
        run()
        timers.single { it.first == FACTS_TIMEOUT_MS }.second()
        answer(room(20.0))
        assertEquals(emptyList<Int>(), sent)
        assertEquals(RunState.CHECKS_UNREADABLE, log.last("r1")!!.state)
        assertEquals(listOf(RoutineNotice.ChecksUnreadable(routines.getValue("r1"), listOf(warm))), notices)
        assertEquals(1, finished)
    }

    @Test
    fun aReaderThatFails_blocks() {
        factsAnswer = { error("no server") }
        add { it.copy(checks = listOf(warm)) }
        run()
        assertEquals(emptyList<Int>(), sent)
        assertEquals(RunState.CHECKS_UNREADABLE, log.last("r1")!!.state)
    }

    @Test
    fun nothingIsRead_whenALocalCheckAlreadyBlocks() {
        // the event is at 00:16 UTC
        add { it.copy(checks = listOf(RoutineCheck.TimeWindow(600, 660), warm)) }
        run()
        assertEquals(emptyList<Pair<String?, FactsNeeded>>(), reads)
        assertEquals(RunState.CHECKS_NOT_MATCHED, log.last("r1")!!.state)
    }

    @Test
    fun theRetry_usesTheReadingOfTheRun_andItsAgeGrows() {
        factsAnswer = { it(room(20.0)) }
        add { it.copy(checks = listOf(warm.copy(maxAgeSeconds = 60))) }
        answer = { ActionAnswer(RunOutcome.FAILED, planned = false) }
        run(mode = RunMode.TEST)
        time += 61_000
        timers.single { it.first == RoutineExecution.RETRY_WAIT_MS }.second()
        assertEquals(listOf(5), sent)
        assertEquals(1, reads.size)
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
            if (it.idx == 7) ActionAnswer(RunOutcome.SENT)
            else ActionAnswer(RunOutcome.FAILED, deviceMissing = true, planned = false)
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
        answer = { ActionAnswer(RunOutcome.FAILED, planned = false) }
        run()
        timers.single { it.first == RoutineExecution.RETRY_WAIT_MS }.second()
        assertEquals(listOf(5, 5), sent)
        assertEquals(listOf(ActionStatus.NO_ANSWER), statuses())
    }

    @Test
    fun aSend_isNeverTriedAgain_andTwoWithoutAnswerEndTheRun() {
        add(action(5), action(6), action(7))
        answer = { ActionAnswer(RunOutcome.FAILED) }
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

    @Test
    fun offRightAfterOn_isNotARepeat() {
        add()
        fun say(word: SpeechAction) =
            execution.start(RunRequest("r1", StarterKind.SPEECH, StarterEvent.FIRE, time, "w${works++}", spoken = word)) { finished++ }
        say(SpeechAction.ON)
        say(SpeechAction.ON)
        assertEquals(1, sent.size)
        say(SpeechAction.OFF)
        assertEquals(2, sent.size)
        say(SpeechAction.OFF)
        assertEquals(2, sent.size)
    }

    private val exactLock = RoutineAction(5, "Door", false, RoutineCommand.FOLLOW_TRIGGER, exact = true)

    @Test
    fun aCheckThatFailsOrCannotBeRead_blocksExactAndAllowedActions() {
        val actions = arrayOf(exactLock, action(6).copy(allowGuarded = true))
        val night = RoutineCheck.Night()
        for (checks in listOf(listOf<RoutineCheck>(RoutineCheck.TimeWindow(100, 200)), listOf(night))) {
            add(*actions) { it.copy(checks = checks) }
            run(eventTime = time)
            time += RoutineExecution.SCAN_DEBOUNCE_MS
        }
        // facts that never come
        factsAnswer = {}
        run()
        timers.toList().forEach { it.second() }
        assertEquals(emptyList<Int>(), sent)
        assertEquals(3, finished)
    }

    @Test
    fun anUncheckedExactRun_readsNothingAndSendsOnce() {
        add(exactLock)
        run()
        assertEquals(emptyList<Pair<String?, FactsNeeded>>(), reads)
        assertEquals(listOf(5), sent)
    }

    private fun start(kind: StarterKind, announced: Boolean = false, mode: RunMode = RunMode.EVENT) {
        execution.start(RunRequest("r1", kind, StarterEvent.CONNECT, time, "w${works++}", mode, announced = announced)) {
            finished++
        }
        time += RoutineExecution.PRESENCE_DEBOUNCE_MS
    }

    @Test
    fun aRoutineWithoutActions_givesOneNotice() {
        add(*emptyArray<RoutineAction>())
        start(StarterKind.WIFI)
        assertEquals(listOf(RoutineNotice.Succeeded(routines.getValue("r1"), StarterKind.WIFI)), notices)
        assertEquals(1, finished)
        assertEquals(0, reloads)
        // the firing point has told it already
        notices.clear()
        start(StarterKind.WIFI, announced = true)
        assertEquals(emptyList<RoutineNotice>(), notices)
    }

    @Test
    fun anAnnouncedEvent_tellsNoSecondSuccess_butStillAFailure() {
        add()
        start(StarterKind.WIFI, announced = true)
        assertEquals(emptyList<RoutineNotice>(), notices)
        answer = { ActionAnswer(RunOutcome.FAILED) }
        start(StarterKind.WIFI, announced = true)
        assertEquals(listOf(RoutineNotice.Failed(routines.getValue("r1"), 1)), notices)
    }

    @Test
    fun widgetsAreReloaded_onceAfterAWifiRunThatMayHaveChangedSomething() {
        add(action(5), action(6))
        start(StarterKind.WIFI)
        assertEquals(1, reloads)
        start(StarterKind.BLUETOOTH)
        start(StarterKind.WIFI, mode = RunMode.TEST)
        answer = { ActionAnswer(RunOutcome.NOTHING_TO_SEND) }
        start(StarterKind.WIFI)
        answer = { ActionAnswer(RunOutcome.SERVER_MISSING) }
        start(StarterKind.WIFI)
        assertEquals(1, reloads)
    }
}
