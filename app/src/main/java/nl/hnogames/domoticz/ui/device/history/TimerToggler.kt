package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticzapi.Containers.ConfigInfo

/**
 * Why a timer could not be changed: [refusal] is the reason of the server when it answered but refused (empty without one),
 * else [error] is what went wrong; [forbidden] means HTTP 403 (not an admin).
 */
data class TimerFailure(val refusal: String?, val error: Exception?, val forbidden: Boolean)

/**
 * Enables or disables the timers of [subject]: the row flips at once in [loader] (and is published on [edits]), and flips
 * back when the server refuses or fails. [serverKey] is read at each toggle (the server the request goes to). A timer with a request under way ignores further taps. Main thread only.
 * After [close] a late answer still rolls back and publishes the reverted value, but no UI callback runs.
 */
class TimerToggler(
    private val loader: HistoryLoader,
    private val writer: TimerWriter,
    private val edits: TimerEdits,
    private val serverKey: () -> String,
    private val subject: HistorySubject
) {
    private val waiting = LinkedHashSet<Int>()
    private var closed = false

    /** Called after the pending set changed. */
    var onPendingChanged: ((Set<Int>) -> Unit)? = null

    /** Called once for each failed request. */
    var onFailure: ((TimerFailure) -> Unit)? = null

    /** The server idx of the timers with a request under way. */
    val pending: Set<Int> get() = waiting.toSet()

    /** Sets timer [timerIdx] to [active]; ignored while it is pending, after close, or when the row is not known. */
    fun toggle(timerIdx: Int, active: Boolean) {
        if (closed || timerIdx in waiting) return
        waiting.add(timerIdx)
        val previous = loader.setTimerActive(timerIdx, active)
        if (previous == null) {
            waiting.remove(timerIdx)
            return
        }
        val server = serverKey()
        publish(server, timerIdx, active)
        changed()
        var answered = false
        writer.setActive(subject, timerIdx, active) { outcome ->
            if (answered) return@setActive
            answered = true
            waiting.remove(timerIdx)
            when (outcome) {
                WriteOutcome.Ok -> changed()
                is WriteOutcome.Refused -> rollback(server, timerIdx, previous, TimerFailure(outcome.message.orEmpty(), null, false))
                is WriteOutcome.Failed -> rollback(server, timerIdx, previous, TimerFailure(null, outcome.error, outcome.forbidden))
            }
        }
    }

    private fun rollback(server: String, timerIdx: Int, previous: Boolean, failure: TimerFailure) {
        loader.setTimerActive(timerIdx, previous)
        publish(server, timerIdx, previous)
        changed()
        if (!closed) onFailure?.invoke(failure)
    }

    private fun publish(server: String, timerIdx: Int, active: Boolean) =
        edits.publish(TimerEdit(server, subject.source, subject.idx, timerIdx, active))

    private fun changed() {
        if (!closed) onPendingChanged?.invoke(pending)
    }

    fun close() {
        closed = true
        onPendingChanged = null
        onFailure = null
    }

    companion object {
        /** [items] with the timers in [pending] marked busy. */
        fun withBusy(items: List<HistoryItem>, pending: Set<Int>): List<HistoryItem> =
            if (pending.isEmpty() && items.none { it is HistoryItem.Timer && it.busy }) items
            else items.map { if (it is HistoryItem.Timer && it.busy != (it.spec.idx in pending)) it.copy(busy = it.spec.idx in pending) else it }
    }
}

/** Who sees the switch: admins (rights 2) and anyone whose rights are unknown. */
object TimerTogglePolicy {
    fun allowed(rights: Int?): Boolean = rights == null || rights >= 2

    /** The rights of [username] in [config]; null when either is missing or the user is not listed. */
    fun rightsOf(config: ConfigInfo?, username: String?): Int? {
        if (config == null || username == null) return null
        return runCatching { config.users?.firstOrNull { it.username == username }?.rights }.getOrNull()
    }
}
