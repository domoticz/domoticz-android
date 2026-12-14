package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.ui.device.KeySource

/** The active state of timer [timerIdx] of the device or scene [source]/[ownerIdx] on the server [serverKey] is now [active]. */
data class TimerEdit(val serverKey: String, val source: KeySource, val ownerIdx: Int, val timerIdx: Int, val active: Boolean)

/** A bus for [TimerEdit]s, so the other screens that show timers follow the History sheet. Main thread only. */
class TimerEdits {
    private val listeners = ArrayList<(TimerEdit) -> Unit>()

    /** Returns the function that unsubscribes [listener] again. */
    fun subscribe(listener: (TimerEdit) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    fun publish(edit: TimerEdit) {
        for (l in listeners.toList()) l(edit)
    }

    companion object {
        @JvmField
        val shared = TimerEdits()
    }
}
