package nl.hnogames.domoticz.widgets

/**
 * The time budget of one widget command (goAsync gives about 10 s). Every step asks how long it may take given what is
 * left: null means "too little time, skip the step". Pure arithmetic on a clock the caller supplies (ms, any origin).
 */
class WidgetDeadline(private val endAt: Long) {
    fun left(now: Long): Long = endAt - now

    /** Fetch before sending (stale cache): it must leave room for a send and the confirmation. */
    fun fetchFirstTimeout(now: Long): Long? =
        (minOf(FETCH_FIRST_MAX_MS, left(now) - SEND_RESERVE_MS - MIN_SEND_MS)).takeIf { it >= MIN_FETCH_FIRST_MS }

    /** The send; the confirmation and the redraw keep [SEND_RESERVE_MS]. Null: do not send at all. */
    fun sendTimeout(now: Long): Long? =
        (minOf(SEND_MAX_MS, left(now) - SEND_RESERVE_MS)).takeIf { it >= MIN_SEND_MS }

    /** The confirming fetch ends [CONFIRM_END_MARGIN_MS] before the deadline. Null: keep the optimistic position. */
    fun confirmTimeout(now: Long): Long? =
        (minOf(CONFIRM_MAX_MS, left(now) - CONFIRM_END_MARGIN_MS)).takeIf { it >= MIN_CONFIRM_MS }

    /** The best-effort fetch after a failed or timed out send (the command may still have run). */
    fun recoveryTimeout(now: Long): Long? =
        (minOf(RECOVERY_MAX_MS, left(now) - RECOVERY_END_MARGIN_MS)).takeIf { it >= MIN_RECOVERY_MS }

    companion object {
        const val TOTAL_MS = 9_000L
        const val FETCH_FIRST_MAX_MS = 3_500L
        const val SEND_MAX_MS = 7_500L
        const val CONFIRM_MAX_MS = 3_000L
        const val RECOVERY_MAX_MS = 3_000L

        /** Kept free after the send: the confirmation window (about 1 s) and its end margin. */
        const val SEND_RESERVE_MS = 2_500L
        const val CONFIRM_END_MARGIN_MS = 1_500L
        const val RECOVERY_END_MARGIN_MS = 1_000L

        const val MIN_FETCH_FIRST_MS = 1_000L
        const val MIN_SEND_MS = 1_500L
        const val MIN_CONFIRM_MS = 500L
        const val MIN_RECOVERY_MS = 500L

        @JvmStatic
        fun startingAt(now: Long): WidgetDeadline = WidgetDeadline(now + TOTAL_MS)
    }
}
