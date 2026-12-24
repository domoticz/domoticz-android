package nl.hnogames.domoticz.routines.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SequentialRunnerTest {
    private var now = 1_000L

    private class Task(val at: Long, val run: () -> Unit) {
        var cancelled = false
    }

    private val tasks = mutableListOf<Task>()
    private val scheduler = RunScheduler { delay, task ->
        val t = Task(now + delay, task)
        tasks += t
        return@RunScheduler { t.cancelled = true }
    }

    private val sent = mutableListOf<Int>()
    private val timeouts = mutableListOf<Long>()
    private val callbacks = mutableListOf<(MemberResult) -> Unit>()
    private val progress = mutableListOf<Pair<Int, MemberResult>>()
    private val finished = mutableListOf<RunReport<Int>>()

    private val listener = object : RunListener<Int> {
        override fun onProgress(report: MemberReport<Int>, done: Int, total: Int) {
            progress += report.member to report.result
        }

        override fun onFinished(report: RunReport<Int>) {
            finished += report
        }
    }

    private fun runner(
        count: Int,
        limits: RunLimits = RunLimits(),
        answer: ((Int) -> MemberResult?)? = null,
    ) = SequentialRunner((1..count).toList(), { now }, scheduler, { member, timeout, callback ->
        sent += member
        timeouts += timeout
        callbacks += callback
        answer?.invoke(member)?.let(callback)
    }, limits)

    private fun answer(result: MemberResult) = callbacks.last()(result)

    /** Moves time to the next live task and runs it. */
    private fun timeOut() {
        val task = tasks.first { !it.cancelled }
        tasks.remove(task)
        now = task.at
        task.run()
    }

    private fun results() = finished.single().members.map { it.result }
    private val sentOk = MemberResult.Sent

    @Test
    fun runsOneAtATimeInOrder_andReportsProgress() {
        runner(3).start(listener)
        assertEquals(listOf(1), sent)
        answer(sentOk)
        assertEquals(listOf(1, 2), sent)
        answer(MemberResult.AlreadyInState)
        answer(sentOk)
        assertEquals(RunEnd.COMPLETED, finished.single().end)
        assertEquals(listOf(sentOk, MemberResult.AlreadyInState, sentOk), results())
        assertEquals(listOf(1, 2, 3), progress.map { it.first })
        assertTrue(tasks.all { it.cancelled })
    }

    @Test
    fun emptyList_finishesOnce() {
        runner(0).start(listener)
        assertEquals(RunEnd.COMPLETED, finished.single().end)
        assertTrue(results().isEmpty())
    }

    @Test
    fun thirtyRun_thirtyOneSendNothing() {
        runner(30) { sentOk }.start(listener)
        assertEquals(30, sent.size)
        sent.clear()
        finished.clear()
        runner(31) { sentOk }.start(listener)
        assertTrue(sent.isEmpty())
        assertEquals(RunEnd.TOO_MANY_MEMBERS, finished.single().end)
        assertEquals(List(31) { MemberResult.NotStarted }, results())
    }

    @Test
    fun memberTimesOutAfterNineSeconds_asNoAnswer() {
        runner(2).start(listener)
        assertEquals(9_000L, timeouts.single())
        timeOut()
        assertEquals(10_000L, now)
        assertEquals(MemberResult.NoAnswer, progress.single().second)
        assertEquals(listOf(1, 2), sent)
    }

    @Test
    fun memberGetsOnlyTheTimeLeft() {
        runner(3).start(listener)
        now += 55_000
        answer(sentOk)
        assertEquals(5_000L, timeouts.last())
    }

    @Test
    fun startsWithExactlyTheMinimumLeft() {
        runner(2).start(listener)
        now += 58_500
        answer(sentOk)
        assertEquals(1_500L, timeouts.last())
    }

    @Test
    fun noNewStepWithUnderTheMinimumLeft() {
        runner(3).start(listener)
        now += 58_501
        answer(sentOk)
        assertEquals(listOf(1), sent)
        assertEquals(RunEnd.OUT_OF_TIME, finished.single().end)
        assertEquals(listOf(sentOk, MemberResult.NotStarted, MemberResult.NotStarted), results())
    }

    @Test
    fun twoNoAnswersInARow_stop() {
        runner(4).start(listener)
        timeOut()
        timeOut()
        assertEquals(listOf(1, 2), sent)
        assertEquals(RunEnd.NO_ANSWERS, finished.single().end)
        assertEquals(
            listOf(MemberResult.NoAnswer, MemberResult.NoAnswer, MemberResult.NotStarted, MemberResult.NotStarted),
            results()
        )
    }

    @Test
    fun refusalAndSuccess_resetTheNoAnswerRow() {
        val answers = listOf(MemberResult.NoAnswer, MemberResult.Refused("x"), MemberResult.NoAnswer, sentOk, MemberResult.NoAnswer)
        runner(5) { answers[it - 1] }.start(listener)
        assertEquals(RunEnd.COMPLETED, finished.single().end)
        assertEquals(answers, results())
    }

    @Test
    fun missingServer_stops() {
        runner(3) { MemberResult.MissingServer }.start(listener)
        assertEquals(listOf(1), sent)
        assertEquals(RunEnd.SERVER_MISSING, finished.single().end)
        assertEquals(listOf(MemberResult.MissingServer, MemberResult.NotStarted, MemberResult.NotStarted), results())
    }

    @Test
    fun missingServerOnTheLastMember_isNotCompleted() {
        runner(2) { if (it == 2) MemberResult.MissingServer else sentOk }.start(listener)
        assertEquals(RunEnd.SERVER_MISSING, finished.single().end)
    }

    @Test
    fun secondNoAnswerOnTheLastMember_isNotCompleted() {
        runner(2) { MemberResult.NoAnswer }.start(listener)
        assertEquals(RunEnd.NO_ANSWERS, finished.single().end)
    }

    @Test
    fun doubleAndLateCallbacksAreIgnored() {
        runner(3).start(listener)
        val first = callbacks.last()
        first(sentOk)
        first(MemberResult.MissingServer)
        assertEquals(listOf(1, 2), sent)
        val second = callbacks.last()
        timeOut()
        second(sentOk)
        assertEquals(listOf(1, 2, 3), sent)
        answer(sentOk)
        answer(sentOk)
        second(sentOk)
        assertEquals(listOf(sentOk, MemberResult.NoAnswer, sentOk), results())
        assertEquals(3, progress.size)
    }

    @Test
    fun exceptionFromExecute_isNoAnswerForThatMember() {
        SequentialRunner(listOf(1, 2, 3), { now }, scheduler, { member, _, callback ->
            if (member == 2) throw IllegalStateException("boom")
            callback(sentOk)
        }).start(listener)
        assertEquals(listOf(sentOk, MemberResult.NoAnswer, sentOk), results())
    }

    @Test
    fun exceptionAfterAnswering_keepsTheAnswer() {
        SequentialRunner(listOf(1), { now }, scheduler, { _, _, callback ->
            callback(sentOk)
            throw IllegalStateException("boom")
        }).start(listener)
        assertEquals(listOf(sentOk), results())
    }

    @Test
    fun synchronousCallbacks_doNotGrowTheStack() {
        val count = 100_000
        runner(count, RunLimits(maxMembers = count)) { sentOk }.start(listener)
        assertEquals((1..count).toList(), sent)
        assertEquals(RunEnd.COMPLETED, finished.single().end)
    }

    @Test
    fun startWorksOnce() {
        val runner = runner(2)
        assertTrue(runner.start(listener))
        assertFalse(runner.start(listener))
        assertEquals(listOf(1), sent)
    }

    @Test
    fun stop_letsTheMemberInFlightFinish() {
        val runner = runner(3)
        runner.start(listener)
        runner.stop()
        assertTrue(finished.isEmpty())
        answer(sentOk)
        assertEquals(listOf(1), sent)
        assertEquals(RunEnd.STOPPED, finished.single().end)
        assertEquals(listOf(sentOk, MemberResult.NotStarted, MemberResult.NotStarted), results())
    }

    @Test
    fun stopBeforeStart_sendsNothing() {
        val runner = runner(2)
        runner.stop()
        runner.start(listener)
        assertTrue(sent.isEmpty())
        assertEquals(RunEnd.STOPPED, finished.single().end)
    }

    @Test
    fun detach_dropsTheListener_andTheRunGoesOn() {
        val runner = runner(2)
        runner.start(listener)
        runner.detach()
        answer(sentOk)
        answer(sentOk)
        assertEquals(listOf(1, 2), sent)
        assertTrue(progress.isEmpty())
        assertTrue(finished.isEmpty())
    }

    @Test
    fun throwingListener_doesNotStallTheRun() {
        var ends = 0
        runner(3) { sentOk }.start(object : RunListener<Int> {
            override fun onProgress(report: MemberReport<Int>, done: Int, total: Int) = throw IllegalStateException()
            override fun onFinished(report: RunReport<Int>) {
                ends++
                throw IllegalStateException()
            }
        })
        assertEquals(listOf(1, 2, 3), sent)
        assertEquals(1, ends)
    }

    @Test
    fun toStringLeavesTheMemberOut() {
        assertFalse(MemberReport("secret", sentOk).toString().contains("secret"))
    }
}
