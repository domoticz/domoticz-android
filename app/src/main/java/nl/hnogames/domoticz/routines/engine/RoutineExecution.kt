package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.RunOutcome
import nl.hnogames.domoticz.routines.run.MemberReport
import nl.hnogames.domoticz.routines.run.MemberResult
import nl.hnogames.domoticz.routines.run.RunEnd
import nl.hnogames.domoticz.routines.run.RunLimits
import nl.hnogames.domoticz.routines.run.RunListener
import nl.hnogames.domoticz.routines.run.RunReport
import nl.hnogames.domoticz.routines.run.RunScheduler
import nl.hnogames.domoticz.routines.run.SequentialRunner
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * EVENT is a starter that fired. The test modes are started by the user: they skip whether the routine and its kind of
 * starter are on, the age of the event and the debounce, write no run log or debounce entry and notify nobody. What may
 * be sent to a device is the same in every mode.
 */
enum class RunMode { EVENT, TEST, TEST_WITHOUT_CHECKS }

/** What a test run tells its listener. */
sealed class RunUpdate {
    /** Routines are paused, so a test sends nothing. */
    object Paused : RunUpdate()

    /** The routine to test does not exist. */
    object NoRoutine : RunUpdate()

    /** The checks do not let it run; [unreadable] when one of them could not be read. Nothing more is sent. */
    data class ChecksBlocked(val unreadable: Boolean) : RunUpdate()

    /** The action at [index] is done. */
    data class Action(val index: Int, val record: ActionRecord, val total: Int) : RunUpdate()

    /** The run is over; [actions] has one record per action. */
    data class Finished(val actions: List<ActionRecord>) : RunUpdate()
}

/** One queued run. [workId] stays the same when the system starts the same work again. */
data class RunRequest(
    val routineId: String,
    val kind: StarterKind,
    val event: StarterEvent,
    val eventTime: Long,
    val workId: String,
    val mode: RunMode = RunMode.EVENT,
    /** The "on" or "off" said with a voice phrase, [SpeechAction.TOGGLE] for neither. */
    val spoken: SpeechAction = SpeechAction.TOGGLE,
    /** The firing point has already notified of this event, so a success is not told again. */
    val announced: Boolean = false,
    /** Where the event came from, more than one when a later event was handed to a waiting run; empty when not known. */
    val starters: List<StarterRef> = emptyList(),
)

/** What came of the lookup and send of one action. */
data class ActionAnswer(
    val outcome: RunOutcome,
    /** What the server said when it refused. */
    val reason: String? = null,
    /** Why the planner refused, when it did. */
    val refusal: RoutineRefusal? = null,
    /** The server has no such device. */
    val deviceMissing: Boolean = false,
    /** The device arrived and was planned on; false means nothing can have been sent. */
    val planned: Boolean = true,
)

/** Looks one action's device up and sends the action; [done] is called once, within [timeoutMs]. */
fun interface ActionPort {
    fun run(routine: Routine, request: RunRequest, action: RoutineAction, timeoutMs: Long, done: (ActionAnswer) -> Unit)
}

/** What the user is told about a run. */
sealed class RoutineNotice {
    abstract val routine: Routine

    data class Succeeded(override val routine: Routine, val kind: StarterKind) : RoutineNotice()

    /** [failed] actions did not end well. */
    data class Failed(override val routine: Routine, val failed: Int) : RoutineNotice()
    data class Interrupted(override val routine: Routine) : RoutineNotice()
    data class ChecksUnreadable(override val routine: Routine, val checks: List<RoutineCheck> = emptyList()) : RoutineNotice()

    /** The run could not be recorded as started, so it did not start. */
    data class NotStarted(override val routine: Routine) : RoutineNotice()

    /** The run came so late after its event that it was dropped. */
    data class TooOld(override val routine: Routine) : RoutineNotice()
}

/**
 * One run of a routine: enabled and master switch, age, debounce, checks, actions. Without Android; not thread safe,
 * everything on one thread. [now] is the wall clock, [clock] a monotonic one.
 */
class RoutineExecution(
    private val log: RoutineRunLog,
    private val find: (String) -> Routine?,
    private val kindEnabled: (StarterKind) -> Boolean,
    /** Reads what the checks need from the routine's server; answers later, on the thread of this run. */
    private val facts: (Routine, FactsNeeded, (CheckFacts) -> Unit) -> Unit,
    private val port: ActionPort,
    private val notify: (RoutineNotice) -> Unit,
    private val scheduler: RunScheduler,
    private val now: () -> Long,
    private val clock: () -> Long,
    private val zone: ZoneId,
    private val locale: Locale,
    private val trace: (String) -> Unit = {},
    private val progress: (RunUpdate) -> Unit = {},
    /** Asked once after a Wi-Fi run that may have changed a device, as after a Wi-Fi starter. */
    private val reloadWidgets: () -> Unit = {},
    /** Premium has ended: a test sends nothing. A starter is refused by [kindEnabled]. */
    private val paused: () -> Boolean,
) {
    private var runner: SequentialRunner<IndexedValue<RoutineAction>>? = null
    private var stopped = false

    /** Read once per run; asking the checks again judges the same answers at a later time. */
    private var read = CheckFacts()

    /** The action in flight finishes; no new one is started. */
    fun stop() {
        stopped = true
        runner?.stop()
    }

    /** [done] is called once, when nothing more happens. */
    fun start(request: RunRequest, done: () -> Unit) {
        val admitted = { routine: Routine? -> if (routine == null) done() else act(routine, request, done) }
        if (request.mode == RunMode.EVENT) admit(request, admitted) else admitTest(request, admitted)
    }

    /** A starter switched off after the event was dispatched no longer runs the routine. */
    private fun starterOn(routine: Routine, request: RunRequest) = request.starters.isEmpty() || request.starters.any { from ->
        routine.starters.any { it.enabled && it.kind == from.kind && it.source == from.source && it.event == from.event }
    }

    /** [done] gets the routine to run; null when it must not run (recorded and told as needed). */
    private fun admit(request: RunRequest, done: (Routine?) -> Unit) {
        val previous = log.last(request.routineId)
        if (previous != null && previous.workId == request.workId) {
            if (previous.state == RunState.RUNNING) {
                log.record(request.routineId, previous.copy(state = RunState.INTERRUPTED))
                find(request.routineId)?.let { notify(RoutineNotice.Interrupted(it)) }
            }
            return done(null)
        }
        val routine = find(request.routineId)
        if (routine == null || !routine.enabled) return done(skip("routine is gone or off"))
        if (!kindEnabled(request.kind)) return done(skip("${request.kind} starters are off"))
        if (!starterOn(routine, request)) return done(skip("starter is off or gone"))
        val direction = RunDirection.of(request.event)
        val window = if (direction == RunDirection.SCAN) SCAN_DEBOUNCE_MS else PRESENCE_DEBOUNCE_MS
        // "off" right after "on" is another command, not a repeat
        fun repeats(last: AcceptedRun?) = last != null && last.direction == direction && last.spoken == request.spoken &&
            request.eventTime - last.eventTime in 0 until window
        if (repeats(log.accepted(request.routineId))) return done(skip("repeated event"))
        if (now() - request.eventTime > MAX_AGE_MS) {
            // repeats that waited in the queue together are told once
            val told = repeats(log.dropped(request.routineId))
            log.drop(request.routineId, direction, request.eventTime, request.spoken)
            if (!told) notify(RoutineNotice.TooOld(routine))
            return done(skip("event is too old"))
        }
        // the marker must be on disk before anything is sent, or a restart would send again
        if (!log.record(request.routineId, record(request, RunState.RUNNING))) {
            notify(RoutineNotice.NotStarted(routine))
            return done(null)
        }
        log.accept(request.routineId, direction, request.eventTime, request.spoken)

        readFacts(routine, request.eventTime) { done(judge(routine, request)) }
    }

    private fun judge(routine: Routine, request: RunRequest): Routine? {
        val result = evaluate(routine, request.eventTime)
        if (result == null || result.tellUnreadable) {
            val unread = result?.blocks.orEmpty().filter { it.reason.unreadable }
            log.record(request.routineId, record(request, RunState.CHECKS_UNREADABLE).copy(blocked = unread.map { it.index }))
            notify(RoutineNotice.ChecksUnreadable(routine, unread.map { it.check }))
            return null
        }
        if (!result.passed) {
            log.record(
                request.routineId, record(request, RunState.CHECKS_NOT_MATCHED).copy(blocked = result.blocks.map { it.index }),
            )
            return skip("checks do not match")
        }
        return routine
    }

    private fun admitTest(request: RunRequest, done: (Routine?) -> Unit) {
        if (paused()) {
            progress(RunUpdate.Paused)
            return done(null)
        }
        val routine = find(request.routineId)
        if (routine == null) {
            progress(RunUpdate.NoRoutine)
            return done(null)
        }
        if (request.mode != RunMode.TEST) return done(routine)
        readFacts(routine, request.eventTime) { done(routine.takeIf { checksPass(it, request.eventTime) }) }
    }

    private fun readFacts(routine: Routine, at: Long, done: () -> Unit) {
        val needed = try {
            RoutineChecks.needed(routine.checks, Instant.ofEpochMilli(at), zone)
        } catch (e: Exception) {
            // evaluate fails the same way, and then nothing runs
            FactsNeeded.NOTHING
        }
        factsWithin(scheduler, needed, { n, answer -> facts(routine, n, answer) }) {
            read = it
            done()
        }
    }

    /** Null when the checks could not be evaluated at all. */
    private fun evaluate(routine: Routine, at: Long) = try {
        RoutineChecks.evaluate(routine.checks, Instant.ofEpochMilli(at), zone, read, locale)
    } catch (e: Exception) {
        null
    }

    /** For a test: tells the listener when the checks block at [at]. */
    private fun checksPass(routine: Routine, at: Long): Boolean {
        val result = evaluate(routine, at)
        if (result?.passed == true) return true
        progress(RunUpdate.ChecksBlocked(result == null || result.tellUnreadable))
        return false
    }

    private fun act(routine: Routine, request: RunRequest, done: () -> Unit) {
        val live = request.mode == RunMode.EVENT
        val results = ArrayList<ActionRecord>()
        val reasons = HashMap<Int, String>()
        val runner = SequentialRunner(
            routine.actions.withIndex().toList(), clock, scheduler,
            execute = { member, timeoutMs, callback ->
                // a test may be looked at for a while, so the checks are asked again right before sending
                if (request.mode == RunMode.TEST && !checksPass(routine, now())) {
                    stop()
                    callback(MemberResult.NotStarted)
                } else send(routine, request, member, timeoutMs) { answer ->
                    val result = resultOf(member.value, answer)
                    if (result is MemberResult.Refused) result.reason?.let { reasons[member.index] = it }
                    callback(result)
                }
            },
            limits = RunLimits(),
        )
        this.runner = runner
        // a stop that came before there was a runner
        if (stopped) runner.stop()
        runner.start(object : RunListener<IndexedValue<RoutineAction>> {
            override fun onProgress(report: MemberReport<IndexedValue<RoutineAction>>, done: Int, total: Int) {
                results.add(actionRecord(report.result, reasons[report.member.index]))
                if (live) log.record(request.routineId, record(request, RunState.RUNNING, results.toList()))
                progress(RunUpdate.Action(report.member.index, results.last(), total))
            }

            override fun onFinished(report: RunReport<IndexedValue<RoutineAction>>) {
                val all = report.members.map { actionRecord(it.result, reasons[it.member.index]) }
                if (!live) {
                    progress(RunUpdate.Finished(all))
                    done()
                    return
                }
                log.record(request.routineId, record(request, RunState.DONE, all))
                progress(RunUpdate.Finished(all))
                if (request.kind == StarterKind.WIFI && all.any { it.status in MAY_HAVE_CHANGED }) reloadWidgets()
                val failed = all.count { it.status != ActionStatus.SENT && it.status != ActionStatus.ALREADY }
                // an event that sent nothing at all, such as leaving on a scene, is no success to report
                if (failed != 0 || report.end != RunEnd.COMPLETED) notify(RoutineNotice.Failed(routine, failed))
                // without actions the routine is there to notify
                else if (!request.announced && (routine.actions.isEmpty() || all.any { it.status == ActionStatus.SENT })) {
                    notify(RoutineNotice.Succeeded(routine, request.kind))
                }
                done()
            }
        })
    }

    /** The first lookup of a run is tried once more after a short wait, only while nothing can have been sent. */
    private fun send(
        routine: Routine, request: RunRequest, member: IndexedValue<RoutineAction>, timeoutMs: Long,
        done: (ActionAnswer) -> Unit,
    ) {
        val startedAt = clock()
        // the port's own deadline ends just before the runner's, so its answer is the one that counts
        port.run(routine, request, member.value, timeoutMs - ANSWER_MARGIN_MS) { answer ->
            val left = timeoutMs - ANSWER_MARGIN_MS - (clock() - startedAt) - RETRY_WAIT_MS
            val retry = member.index == 0 && !stopped && !answer.planned && !answer.deviceMissing &&
                answer.outcome == RunOutcome.FAILED && left >= MIN_RETRY_MS
            if (!retry) done(answer)
            else scheduler.schedule(RETRY_WAIT_MS) {
                if (stopped || (request.mode == RunMode.TEST && !checksPass(routine, now()))) done(answer)
                else port.run(routine, request, member.value, left, done)
            }
        }
    }

    private fun resultOf(action: RoutineAction, answer: ActionAnswer): MemberResult = when {
        answer.deviceMissing -> MemberResult.Refused(RoutineRefusal.MISSING.name)
        answer.refusal != null -> MemberResult.Refused(answer.refusal.name)
        else -> RoutineActionPlanner.memberResult(answer.outcome, answer.reason)
    }

    private fun actionRecord(result: MemberResult, reason: String?) = ActionRecord(
        when (result) {
            MemberResult.Sent -> ActionStatus.SENT
            MemberResult.AlreadyInState -> ActionStatus.ALREADY
            is MemberResult.Refused -> ActionStatus.REFUSED
            MemberResult.NoAnswer -> ActionStatus.NO_ANSWER
            MemberResult.MissingServer -> ActionStatus.SERVER_MISSING
            MemberResult.NotStarted -> ActionStatus.NOT_STARTED
        },
        reason,
    )

    private fun record(request: RunRequest, state: RunState, actions: List<ActionRecord> = emptyList()) =
        RoutineRunRecord(request.workId, request.eventTime, request.event, state, actions, spoken = request.spoken)

    private fun skip(why: String): Routine? {
        trace("Routine not run: $why")
        return null
    }

    companion object {
        const val MAX_AGE_MS = 2 * 60 * 1000L
        const val SCAN_DEBOUNCE_MS = 3_000L
        const val PRESENCE_DEBOUNCE_MS = 60_000L
        const val RETRY_WAIT_MS = 1_000L
        private const val MIN_RETRY_MS = 1_500L
        private val MAY_HAVE_CHANGED = setOf(ActionStatus.SENT, ActionStatus.REFUSED, ActionStatus.NO_ANSWER)
        private const val ANSWER_MARGIN_MS = 200L
    }
}
