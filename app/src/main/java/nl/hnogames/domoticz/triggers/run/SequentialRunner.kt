package nl.hnogames.domoticz.triggers.run

/** What came of one member of a run. */
sealed class MemberResult {
    /** The server answered OK. */
    object Sent : MemberResult()

    /** Nothing had to be sent: the member already is in the wanted state. */
    object AlreadyInState : MemberResult()

    /** The server or the caller refused it. The run goes on. */
    data class Refused(val reason: String?) : MemberResult()

    /** No answer, an error or a timeout: it may have run. */
    object NoAnswer : MemberResult()

    /** The server it belongs to is no longer configured. Ends the run. */
    object MissingServer : MemberResult()

    /** The run ended before this member; nothing was sent for it. */
    object NotStarted : MemberResult()
}

/** Why a run ended. */
enum class RunEnd {
    /** Every member was tried. */
    COMPLETED,

    /** More members than allowed: nothing was sent. */
    TOO_MANY_MEMBERS,
    OUT_OF_TIME,
    NO_ANSWERS,
    SERVER_MISSING,
    STOPPED,
}

data class MemberReport<M>(val member: M, val result: MemberResult) {
    /** The member is left out: it can hold device data or a passcode. */
    override fun toString() = "MemberReport($result)"
}

/** [members] holds one report per member, in the order given. */
data class RunReport<M>(val members: List<MemberReport<M>>, val end: RunEnd)

data class RunLimits(
    val maxMembers: Int = 30,
    val memberTimeoutMs: Long = 9_000,
    val totalTimeoutMs: Long = 60_000,
    /** No new member is started with less time than this left. */
    val minStepMs: Long = 1_500,
    val maxNoAnswersInRow: Int = 2,
)

/** Runs a task later, on the runner's thread. Returns the way to cancel it. */
fun interface RunScheduler {
    fun schedule(delayMs: Long, task: () -> Unit): () -> Unit
}

interface RunListener<M> {
    /** A member that was tried is done. [done] of [total]. Members that are not started are only in the final report. */
    fun onProgress(report: MemberReport<M>, done: Int, total: Int) {}

    fun onFinished(report: RunReport<M>)
}

/**
 * Runs [execute] for the members one after the other, within [limits]. A run is used once.
 *
 * Threading: not thread safe. [start], [stop], [detach], the callback given to [execute] and the tasks of [scheduler]
 * must all be on one thread (the main thread in the app). [clock] must be monotonic, in milliseconds.
 *
 * [execute] gets the time the member has, and reports once through its callback, during the call or later. The runner
 * times the member out itself; a second or late report is ignored. An exception from [execute] counts as
 * [MemberResult.NoAnswer]. Exceptions from the listener are ignored, so the run always ends.
 */
class SequentialRunner<M>(
    members: List<M>,
    private val clock: () -> Long,
    private val scheduler: RunScheduler,
    private val execute: (member: M, timeoutMs: Long, callback: (MemberResult) -> Unit) -> Unit,
    private val limits: RunLimits = RunLimits(),
) {
    private val members = members.toList()
    private val reports = ArrayList<MemberReport<M>>()
    private var listener: RunListener<M>? = null
    private var startedAt = 0L
    private var started = false
    private var stopRequested = false
    private var halt: RunEnd? = null
    private var noAnswers = 0
    private var inFlight = false
    private var pumping = false
    private var finished = false

    /** False when the run was started before; [listener] is then not used. */
    fun start(listener: RunListener<M>): Boolean {
        if (started) return false
        started = true
        this.listener = listener
        startedAt = clock()
        if (members.size > limits.maxMembers) finish(RunEnd.TOO_MANY_MEMBERS) else pump()
        return true
    }

    /** The member in flight finishes; no new one is started. */
    fun stop() {
        stopRequested = true
    }

    /** Drops the listener; the run goes on. */
    fun detach() {
        listener = null
    }

    /** A loop, so members that report during [execute] do not build up the stack. */
    private fun pump() {
        if (pumping) return
        pumping = true
        while (!finished && !inFlight) step()
        pumping = false
    }

    private fun step() {
        val left = limits.totalTimeoutMs - (clock() - startedAt)
        val end = when {
            halt != null -> halt
            reports.size == members.size -> RunEnd.COMPLETED
            stopRequested -> RunEnd.STOPPED
            left < limits.minStepMs -> RunEnd.OUT_OF_TIME
            else -> null
        }
        if (end != null) finish(end) else launch(members[reports.size], minOf(limits.memberTimeoutMs, left))
    }

    private fun launch(member: M, timeoutMs: Long) {
        inFlight = true
        var settled = false
        var cancel: () -> Unit = {}
        val settle = { result: MemberResult ->
            if (!settled) {
                settled = true
                cancel()
                record(member, result)
            }
        }
        cancel = scheduler.schedule(timeoutMs) { settle(MemberResult.NoAnswer) }
        try {
            execute(member, timeoutMs, settle)
        } catch (e: Exception) {
            settle(MemberResult.NoAnswer)
        }
    }

    private fun record(member: M, result: MemberResult) {
        noAnswers = if (result == MemberResult.NoAnswer) noAnswers + 1 else 0
        if (result == MemberResult.MissingServer) halt = RunEnd.SERVER_MISSING
        else if (noAnswers >= limits.maxNoAnswersInRow) halt = RunEnd.NO_ANSWERS
        val report = MemberReport(member, result)
        reports.add(report)
        runCatching { listener?.onProgress(report, reports.size, members.size) }
        inFlight = false
        pump()
    }

    private fun finish(end: RunEnd) {
        finished = true
        for (i in reports.size until members.size) reports.add(MemberReport(members[i], MemberResult.NotStarted))
        val report = RunReport(reports.toList(), end)
        runCatching { listener?.onFinished(report) }
        listener = null
    }
}
