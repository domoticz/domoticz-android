package nl.hnogames.domoticz.ui.device.security

import nl.hnogames.domoticzapi.DomoticzValues.Security.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityPanelRunnerTest {
    private class Fake : SecurityPanelRunner.Timers, SecurityPanelRunner.Sender, SecurityPanelRunner.Listener {
        var finish: (() -> Unit)? = null
        var cancelled = false
        val sent = mutableListOf<SecurityPlan.Send>()
        var reply: ((Boolean) -> Unit)? = null
        val outcomes = mutableListOf<SecurityOutcome>()
        val countdowns = mutableListOf<String>()
        var busy = false

        override fun start(totalMs: Long, onTick: (Long) -> Unit, onFinish: () -> Unit): CountdownHandle {
            finish = { if (!cancelled) onFinish() }
            onTick(totalMs)
            return CountdownHandle { cancelled = true }
        }

        override fun send(plan: SecurityPlan.Send, onResult: (Boolean) -> Unit) {
            sent += plan
            reply = onResult
        }

        override fun onBusy(busy: Boolean) { this.busy = busy }
        override fun onCountdown(text: String) { countdowns += text }
        override fun onOutcome(outcome: SecurityOutcome) { outcomes += outcome }
    }

    private val fake = Fake()
    private val runner = SecurityPanelRunner(fake, fake, fake)
    private val delayed = SecurityPlan.Send(Status.ARMAWAY, "h", 5000)

    @Test
    fun cancelCountdownResetsBusy() {
        runner.run(delayed)
        assertTrue(runner.busy)
        runner.cancelCountdown()
        assertFalse(runner.busy)
        assertFalse(fake.busy)
        assertEquals("", fake.countdowns.last())
    }

    @Test
    fun cancelBeforeCompletionSendsNothing() {
        runner.run(delayed)
        runner.cancelCountdown()
        fake.finish?.invoke()
        assertTrue(fake.sent.isEmpty())
    }

    @Test
    fun completedCountdownSendsExactlyOnce() {
        runner.run(delayed)
        fake.finish?.invoke()
        runner.cancelCountdown()
        assertEquals(listOf(delayed), fake.sent)
        fake.reply?.invoke(true)
        assertEquals(listOf(SecurityOutcome.DONE), fake.outcomes)
    }

    @Test
    fun noDelaySendsAtOnceAndASecondPressIsIgnored() {
        val now = SecurityPlan.Send(Status.DISARM, "h", 0)
        runner.run(now)
        runner.run(now)
        assertEquals(1, fake.sent.size)
    }

    @Test
    fun failedSendFreesTheSheet() {
        runner.run(SecurityPlan.Send(Status.DISARM, "h", 0))
        fake.reply?.invoke(false)
        assertEquals(listOf(SecurityOutcome.FAILED), fake.outcomes)
        assertFalse(runner.busy)
    }

    @Test
    fun wrongPinReportsAndStaysFree() {
        runner.run(SecurityPlan.WrongPin)
        assertEquals(listOf(SecurityOutcome.WRONG_PIN), fake.outcomes)
        assertFalse(runner.busy)
    }
}
