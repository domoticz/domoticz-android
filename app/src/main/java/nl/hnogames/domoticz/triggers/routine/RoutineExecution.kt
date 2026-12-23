package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.run.MemberReport
import nl.hnogames.domoticz.triggers.run.MemberResult
import nl.hnogames.domoticz.triggers.run.RunEnd
import nl.hnogames.domoticz.triggers.run.RunLimits
import nl.hnogames.domoticz.triggers.run.RunListener
import nl.hnogames.domoticz.triggers.run.RunReport
import nl.hnogames.domoticz.triggers.run.RunScheduler
import nl.hnogames.domoticz.triggers.run.SequentialRunner
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** One queued run. [workId] stays the same when the system starts the same work again. */
data class RunRequest(
    val routineId: String,
    val kind: TriggerKind,
    val event: TriggerEvent,
    val eventTime: Long,
    val workId: String,
)

/** What came of the lookup and send of one action. */
data class ActionAnswer(
    val outcome: TriggerOutcome,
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

    data class Succeeded(override val routine: Routine, val kind: TriggerKind) : RoutineNotice()

    /** [failed] actions did not end well. */
    data class Failed(override val routine: Routine, val failed: Int) : RoutineNotice()
    data class Interrupted(override val routine: Routine) : RoutineNotice()
    data class ChecksUnreadable(override val routine: Routine) : RoutineNotice()

    /** The run could not be recorded as started, so it did not start. */
    data class NotStarted(override val routine: Routine) : RoutineNotice()
}

/**
 * One run of a routine: enabled and master switch, age, debounce, checks, actions. Without Android; not thread safe,
 * everything on one thread. [now] is the wall clock, [clock] a monotonic one.
 */
class RoutineExecution(
    private val log: RoutineRunLog,
    private val find: (String) -> Routine?,
    private val kindEnabled: (TriggerKind) -> Boolean,
    private val facts: (FactsNeeded) -> CheckFacts,
    private val port: ActionPort,
    private val notify: (RoutineNotice) -> Unit,
    private val scheduler: RunScheduler,
    private val now: () -> Long,
    private val clock: () -> Long,
    private val zone: ZoneId,
    private val locale: Locale,
    private val trace: (String) -> Unit = {},
) {
    private var runner: SequentialRunner<IndexedValue<RoutineAction>>? = null
    private var stopped = false

    /** The action in flight finishes; no new one is started. */
    fun stop() {
        stopped = true
        runner?.stop()
    }

    /** [done] is called once, when nothing more happens. */
    fun start(request: RunRequest, done: () -> Unit) {
        val routine = admit(request)
        if (routine == null) done() else act(routine, request, done)
    }

    /** The routine to run; null when it must not run (recorded and told as needed). */
    private fun admit(request: RunRequest): Routine? {
        val previous = log.last(request.routineId)
        if (previous != null && previous.workId == request.workId) {
            if (previous.state == RunState.RUNNING) {
                log.record(request.routineId, previous.copy(state = RunState.INTERRUPTED))
                find(request.routineId)?.let { notify(RoutineNotice.Interrupted(it)) }
            }
            return null
        }
        val routine = find(request.routineId)
        if (routine == null || !routine.enabled) return skip("routine is gone or off")
        if (!kindEnabled(request.kind)) return skip("${request.kind} triggers are off")
        if (now() - request.eventTime > MAX_AGE_MS) return skip("event is too old")

        val direction = RunDirection.of(request.event)
        val last = log.accepted(request.routineId)
        val window = if (direction == RunDirection.SCAN) SCAN_DEBOUNCE_MS else PRESENCE_DEBOUNCE_MS
        if (last != null && last.first == direction && request.eventTime - last.second in 0 until window) {
            return skip("repeated event")
        }
        // the marker must be on disk before anything is sent, or a restart would send again
        if (!log.record(request.routineId, record(request, RunState.RUNNING))) {
            notify(RoutineNotice.NotStarted(routine))
            return null
        }
        log.accept(request.routineId, direction, request.eventTime)

        val result = try {
            val at = Instant.ofEpochMilli(request.eventTime)
            val needed = RoutineChecks.needed(routine.checks, at, zone)
            RoutineChecks.evaluate(routine.checks, at, zone, facts(needed), locale)
        } catch (e: Exception) {
            null
        }
        if (result == null || (!result.passed && result.unreadable)) {
            log.record(request.routineId, record(request, RunState.CHECKS_UNREADABLE))
            notify(RoutineNotice.ChecksUnreadable(routine))
            return null
        }
        if (!result.passed) {
            log.record(request.routineId, record(request, RunState.CHECKS_NOT_MATCHED))
            return skip("checks do not match")
        }
        return routine
    }

    private fun act(routine: Routine, request: RunRequest, done: () -> Unit) {
        val results = ArrayList<ActionRecord>()
        val reasons = HashMap<Int, String>()
        val runner = SequentialRunner(
            routine.actions.withIndex().toList(), clock, scheduler,
            execute = { member, timeoutMs, callback ->
                send(routine, request, member, timeoutMs) { answer ->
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
                log.record(request.routineId, record(request, RunState.RUNNING, results.toList()))
            }

            override fun onFinished(report: RunReport<IndexedValue<RoutineAction>>) {
                val all = report.members.map { actionRecord(it.result, reasons[it.member.index]) }
                log.record(request.routineId, record(request, RunState.DONE, all))
                val failed = all.count { it.status != ActionStatus.SENT && it.status != ActionStatus.ALREADY }
                // an event that sent nothing at all, such as leaving on a scene, is no success to report
                if (failed != 0 || report.end != RunEnd.COMPLETED) notify(RoutineNotice.Failed(routine, failed))
                else if (all.any { it.status == ActionStatus.SENT }) notify(RoutineNotice.Succeeded(routine, request.kind))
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
                answer.outcome == TriggerOutcome.FAILED && left >= MIN_RETRY_MS
            if (!retry) done(answer)
            else scheduler.schedule(RETRY_WAIT_MS) {
                if (stopped) done(answer)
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
        RoutineRunRecord(request.workId, request.eventTime, request.event, state, actions)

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
        private const val ANSWER_MARGIN_MS = 200L
    }
}
