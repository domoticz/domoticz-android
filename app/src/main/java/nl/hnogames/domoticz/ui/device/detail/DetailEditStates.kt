package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import nl.hnogames.domoticz.ui.device.card.SendDebouncer

/**
 * The send and keep decisions of the level slider, without a view: when a level goes out (thumb released, or a pause
 * after keys), when a refresh may move the thumb, and what happens to a level that still waits when the sheet is torn
 * down. [onSend] reports a level on the device's own scale. Pure, tested on the JVM.
 */
class LevelEditState(clock: () -> Long, scheduler: DebounceScheduler, private val onSend: (Int) -> Unit) {
    val hold = LiveEdit(clock)

    /** A protected device asks for a password per send: a level that waits is dropped, never sent from a closing sheet. */
    var isProtected = false

    private val debouncer = SendDebouncer(clock, scheduler) { raw -> sendNow(raw) }

    val pending: Int? get() = debouncer.pending

    private fun sendNow(raw: Int) {
        hold.sent()
        onSend(raw)
    }

    fun dragStarted() {
        hold.dragging = true
        debouncer.cancel()
    }

    /** The thumb was released: the level goes out at once. */
    fun dragStopped(raw: Int) {
        hold.dragging = false
        debouncer.cancel()
        sendNow(raw)
    }

    /** The thumb is gone without a release event (the view was detached or rebuilt): nothing is held any more. */
    fun dragAbandoned() {
        hold.dragging = false
    }

    /** The user moved the slider by keys or TalkBack (not by the thumb). */
    fun movedByUser(raw: Int) {
        if (!hold.dragging) debouncer.submit(raw)
    }

    /** True when the refresh must not move the thumb; ends the hold when the thumb is already on [wanted]. */
    fun keepsUserValue(thumbIsOnModel: Boolean): Boolean {
        val busy = hold.busy(debouncer.pending != null)
        if (busy && thumbIsOnModel) hold.settled()
        return busy
    }

    /** The sheet is closing or rebuilt: a waiting level of a plain device goes out, one of a protected device is dropped. */
    fun teardown() {
        if (isProtected) debouncer.cancel() else debouncer.flush()
    }
}

/**
 * The state of the setpoint control, without a view. The stops are indexes of a [SetpointSpec]. [onSend] gets the index
 * to send; the page may still not send it (busy, password cancelled or wrong, error), see [onModel].
 *
 * - LIVE: every change is sent after a pause (or at the release of the thumb). A change is compared with the stop
 *   that was LAST SENT while the hold after that send runs (the device has not answered yet and the model is stale),
 *   else with the stop of the model: going back to the stop that was sent before the answer arrives is sent again.
 * - CONFIRM (protected): the change waits for Set. It is compared with the model only, so Set can retry after a
 *   cancelled or wrong password. The change is kept while the user is editing and for the hold after Set; if the
 *   device did not take it by then, the control returns to the device value.
 * - READ_ONLY: nothing is edited.
 *
 * Pure, tested on the JVM.
 */
class SetpointEditState(clock: () -> Long, scheduler: DebounceScheduler, private val onSend: (Int) -> Unit) {
    val hold = LiveEdit(clock)
    var input = SetpointInput.READ_ONLY
        private set
    var modelIndex = 0
        private set
    var modelValue = Double.NaN
        private set

    /** The stop the user picked that the device does not show yet, or null. */
    var userIndex: Int? = null
        private set

    /** The stop last sent, valid until the device shows it or the hold ends. */
    private var lastSent: Int? = null

    private val debouncer = SendDebouncer(clock, scheduler) { index -> send(index) }

    val modelKnown: Boolean get() = !modelValue.isNaN()
    val pending: Int? get() = debouncer.pending

    /** The stop shown by the slider and the buttons. */
    val shownIndex: Int get() = userIndex ?: modelIndex

    /** The value to show as text: the user's stop, else the device's own value (not snapped), else null (unknown). */
    fun shownValue(valueAt: (Int) -> Double): Double? = userIndex?.let(valueAt) ?: if (modelKnown) modelValue else null

    /** Set is usable while there is a stop that differs from the device's. */
    fun canSet(): Boolean = userIndex != null && !(modelKnown && userIndex == modelIndex)

    private fun baseline(): Int? =
        if (input == SetpointInput.LIVE && hold.holding() && lastSent != null) lastSent
        else if (modelKnown) modelIndex else null

    private fun send(index: Int) {
        // a LIVE change waiting for its pause must not go out after the model made the control read-only
        if (input == SetpointInput.READ_ONLY) return
        if (index == baseline()) return
        lastSent = index
        hold.sent()
        onSend(index)
    }

    /** The user picked [index] (already clamped). Returns nothing; a LIVE change waits for its pause unless the thumb is down. */
    fun moved(index: Int) {
        if (input == SetpointInput.READ_ONLY) return
        userIndex = index
        // a CONFIRM edit starts a new try; a LIVE one must remember what was sent
        if (input == SetpointInput.CONFIRM) lastSent = null
        if (input == SetpointInput.LIVE && !hold.dragging) debouncer.submit(index)
    }

    fun dragStarted() {
        hold.dragging = true
        debouncer.cancel()
    }

    fun dragStopped() {
        hold.dragging = false
        debouncer.cancel()
        if (input == SetpointInput.LIVE) userIndex?.let { send(it) }
    }

    fun dragAbandoned() {
        hold.dragging = false
    }

    /** The Set button of CONFIRM. */
    fun setPressed() {
        if (input == SetpointInput.CONFIRM) userIndex?.let { send(it) }
    }

    /** A new model: what the user picked is kept while it is being edited, waits to be sent, or the device has not answered yet. */
    fun onModel(input: SetpointInput, modelIndex: Int, modelValue: Double) {
        this.input = input
        this.modelIndex = modelIndex
        this.modelValue = modelValue
        // the device shows what was sent: the hold is over
        if (modelKnown && lastSent == modelIndex) {
            lastSent = null
            hold.settled()
            if (userIndex == modelIndex) userIndex = null
        }
        val user = userIndex ?: return
        if (lastSent == null && modelKnown && user == modelIndex) {
            // the user is back on the device's value and nothing is out
            userIndex = null
            return
        }
        val keep = when (input) {
            SetpointInput.LIVE -> hold.busy(debouncer.pending != null)
            // editing (nothing sent), or Set was pressed and the device has not answered yet
            SetpointInput.CONFIRM -> lastSent == null || hold.holding()
            SetpointInput.READ_ONLY -> false
        }
        if (!keep) {
            userIndex = null
            lastSent = null
        }
    }

    /** The sheet is closing or rebuilt. Only LIVE waits in the debouncer, and it is never protected: it goes out. */
    fun teardown() {
        if (input == SetpointInput.LIVE) debouncer.flush() else debouncer.cancel()
    }
}

/** Lets a click through once per [gapMs] (a double tap sends one command). */
class ClickGuard(private val clock: () -> Long, private val gapMs: Long = GAP_MS) {
    private var last = Long.MIN_VALUE

    fun allow(): Boolean {
        val now = clock()
        if (last != Long.MIN_VALUE && now - last < gapMs) return false
        last = now
        return true
    }

    companion object {
        const val GAP_MS = 1000L
    }
}
