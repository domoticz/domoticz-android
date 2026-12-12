package nl.hnogames.domoticz.ui.device.security

/** A running countdown; [cancel] stops it before [SecurityPanelRunner.Timers.start]'s onFinish. */
fun interface CountdownHandle {
    fun cancel()
}

/**
 * The press-to-send flow of the security panel, free of Android so it can be tested: wrong PIN, optional on-delay
 * countdown, one send. [timers] and [sender] are injected; the view model gives a CountDownTimer and the Domoticz call.
 * Whatever ends a press (wrong PIN, failure, cancel) leaves [busy] false again; only a started send or countdown keeps it true.
 */
class SecurityPanelRunner(
    private val timers: Timers,
    private val sender: Sender,
    private val listener: Listener,
) {
    fun interface Timers {
        /** Calls [onTick] with the milliseconds left about every second and [onFinish] once at the end, unless cancelled. */
        fun start(totalMs: Long, onTick: (Long) -> Unit, onFinish: () -> Unit): CountdownHandle
    }

    fun interface Sender {
        /** Sends [plan]; calls [onResult] once with true on success, false on an error. */
        fun send(plan: SecurityPlan.Send, onResult: (Boolean) -> Unit)
    }

    interface Listener {
        fun onBusy(busy: Boolean)
        fun onCountdown(text: String)
        fun onOutcome(outcome: SecurityOutcome)
    }

    private var handle: CountdownHandle? = null

    var busy = false
        private set

    private fun setBusy(value: Boolean) {
        busy = value
        listener.onBusy(value)
    }

    /** Runs [plan]; ignored while a press is busy. */
    fun run(plan: SecurityPlan) {
        if (busy) return
        setBusy(true)
        when (plan) {
            SecurityPlan.WrongPin -> {
                listener.onOutcome(SecurityOutcome.WRONG_PIN)
                setBusy(false)
            }
            is SecurityPlan.Send ->
                if (plan.delayMs <= 0) send(plan)
                else handle = timers.start(
                    plan.delayMs,
                    { listener.onCountdown(SecurityPanelLogic.countdownText(it)) },
                    {
                        handle = null
                        listener.onCountdown("")
                        send(plan)
                    },
                )
        }
    }

    private fun send(plan: SecurityPlan.Send) {
        sender.send(plan) { ok ->
            if (ok) listener.onOutcome(SecurityOutcome.DONE)
            else {
                listener.onOutcome(SecurityOutcome.FAILED)
                setBusy(false)
            }
        }
    }

    /** Ends a running countdown, sends nothing and frees the sheet again. A send already out is not affected. */
    fun cancelCountdown() {
        val running = handle ?: return
        handle = null
        running.cancel()
        listener.onCountdown("")
        setBusy(false)
    }
}
