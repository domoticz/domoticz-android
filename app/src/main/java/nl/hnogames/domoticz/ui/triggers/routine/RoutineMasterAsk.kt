package nl.hnogames.domoticz.ui.triggers.routine

import android.content.Context
import android.widget.Toast
import androidx.fragment.app.FragmentManager
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.ui.triggers.RoutineConfirmDialog
import nl.hnogames.domoticz.ui.triggers.TriggerMasterPrefs
import nl.hnogames.domoticz.ui.triggers.TriggerTexts

/**
 * After a routine was switched on outside the editor: says which master switches it needs are off and offers to switch
 * them on. The yes is a [RoutineConfirmDialog] answer with the kinds as payload, see [kinds].
 *
 * The caller keeps the ids in saved state until the question could be shown, see [RoutineMasterPlan.ask].
 */
internal object RoutineMasterAsk {
    /** Returns the [ids] that still have to be asked about. */
    fun show(context: Context, fm: FragmentManager, action: String, ids: Set<String>, routines: List<Routine>): Set<String> =
        RoutineMasterPlan.ask(ids, routines, { TriggerMasterPrefs.isOn(context, it) }) { ask(context, fm, action, it) }

    private fun ask(context: Context, fm: FragmentManager, action: String, plan: RoutineMasterPlan): Boolean {
        val names = plan.off.joinToString(", ") { TriggerTexts.kindName(context, it) }
        return RoutineConfirmDialog.show(
            fm, action, plan.off.joinToString(",") { it.name },
            context.getString(R.string.routine_master_ask_title, names),
            if (plan.others == 0) context.getString(R.string.routine_master_off)
            else context.resources.getQuantityString(R.plurals.routine_master_ask, plan.others, plan.others),
            context.getString(R.string.routine_master_ask_yes),
        )
    }

    fun kinds(payload: String): List<TriggerKind> =
        payload.split(',').mapNotNull { name -> TriggerKind.values().firstOrNull { it.name == name } }

    /** Names what could not be switched on, as it needs a permission or is refused. */
    fun tellNeeded(context: Context, off: List<TriggerKind>) {
        if (off.isEmpty()) return
        val names = off.joinToString(", ") { TriggerTexts.kindName(context, it) }
        Toast.makeText(context.applicationContext, context.getString(R.string.routine_master_needed, names), Toast.LENGTH_LONG).show()
    }
}
