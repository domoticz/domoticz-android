package nl.hnogames.domoticz.routines.engine

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.billing.EntitlementRepository

/** What the user is told about once premium has ended. */
internal enum class LapsedNotice { PAUSED, WAITING }

/**
 * One notification for an ended period: that the routines are paused, or else how much waits on the Routines screen,
 * routines that were converted as off and repair notices. Never both.
 */
object RoutineLapsed {
    /** Routines that are off for a reason or wait to be allowed, and what the conversion could not carry over. */
    internal fun count(routines: List<Routine>, repairs: List<StoredRepair>): Int =
        routines.count { r -> !r.enabled && r.note != null || r.actions.any { it.unconfirmed } } +
            repairs.count { it.origin == RepairOrigin.MIGRATION }

    /** [paused]: the store has said that there is no premium; no answer is not "no". */
    internal fun due(paused: Boolean, enabled: Int, waiting: Int): LapsedNotice? = when {
        !paused -> null
        enabled > 0 -> LapsedNotice.PAUSED
        waiting > 0 -> LapsedNotice.WAITING
        else -> null
    }

    /**
     * At the start of the app and after every change of the premium state. [also] is added to a notice which is shown
     * now; true when that happened.
     */
    fun check(context: Context, also: String? = null): Boolean {
        val app = context.applicationContext
        val log = RoutineRunLog.of(app)
        // the next end is told again
        if (EntitlementRepository.isPremium()) {
            log.resetPausedNotice()
            return false
        }
        var carried = false
        fun show(title: Int, text: String): Boolean {
            val shown = RoutineNotifications.lapsed(
                app, app.getString(title), listOfNotNull(text, also).joinToString("\n"),
            )
            if (shown && also != null) carried = true
            return shown
        }
        val store = RoutineStore.of(app)
        val waiting = count(store.ready(), store.repairs())
        when (due(EntitlementRepository.isPaused(), store.ready().count { it.enabled }, waiting)) {
            LapsedNotice.PAUSED -> log.takePausedNotice {
                show(R.string.routines_paused_notice_title, app.getString(R.string.routines_paused_notice))
            }
            LapsedNotice.WAITING -> log.takeLapsedNotice {
                show(
                    R.string.routine_upgrade_notice_title,
                    app.resources.getQuantityString(R.plurals.routine_lapsed, waiting, waiting),
                )
            }
            null -> Unit
        }
        return carried
    }
}
