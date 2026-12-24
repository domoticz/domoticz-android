package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters
import nl.hnogames.domoticz.widgets.WidgetEntitlement
import nl.hnogames.domoticz.widgets.WidgetPremium

/**
 * Without premium the trigger screen cannot be opened, so routines that were converted as off and repair notices cannot
 * be reached. Tells once how many there are. It only asks whether the user has premium.
 */
object RoutineLapsed {
    /** Routines that are off for a reason or wait to be allowed, and what the conversion could not carry over. */
    internal fun count(routines: List<Routine>, repairs: List<StoredRepair>): Int =
        routines.count { r -> !r.enabled && r.note != null || r.actions.any { it.unconfirmed } } +
            repairs.count { it.origin == RepairOrigin.MIGRATION }

    /** Only when the store has said that there is no premium; no answer is not "no". */
    internal fun due(premium: WidgetPremium, count: Int): Boolean = premium == WidgetPremium.FREE && count > 0

    /** When the app starts, after the store is set up. */
    @JvmStatic
    fun atStart(context: Context) {
        if (!RoutineStarters.OWN_STARTERS) return
        val app = context.applicationContext
        val store = RoutineStore.of(app)
        val log = RoutineRunLog.of(app)
        if (log.lapsedTold() || count(store.ready(), store.repairs()) == 0) return
        WidgetEntitlement.resolveRepository { premium ->
            val count = count(store.ready(), store.repairs())
            if (due(premium, count)) log.takeLapsedNotice {
                RoutineNotifications.lapsed(app, app.resources.getQuantityString(R.plurals.routine_lapsed, count, count))
            }
        }
    }
}
