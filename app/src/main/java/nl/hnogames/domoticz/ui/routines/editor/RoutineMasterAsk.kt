package nl.hnogames.domoticz.ui.routines.editor

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import android.content.Context
import androidx.fragment.app.FragmentManager
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.Routine
import nl.hnogames.domoticz.ui.routines.RoutineConfirmDialog
import nl.hnogames.domoticz.ui.routines.KindMasterPrefs
import nl.hnogames.domoticz.ui.routines.StarterTexts

/**
 * After a routine was switched on outside the editor: says which master switches it needs are off and offers to switch
 * them on. The yes is a [RoutineConfirmDialog] answer with the kinds as payload, see [kinds].
 *
 * The caller keeps the ids in saved state until the question could be shown, see [RoutineMasterPlan.ask].
 */
internal object RoutineMasterAsk {
    /** Returns the [ids] that still have to be asked about. */
    fun show(context: Context, fm: FragmentManager, action: String, ids: Set<String>, routines: List<Routine>): Set<String> =
        RoutineMasterPlan.ask(ids, routines, { KindMasterPrefs.isOn(context, it) }) { ask(context, fm, action, it) }

    private fun ask(context: Context, fm: FragmentManager, action: String, plan: RoutineMasterPlan): Boolean {
        val names = plan.off.joinToString(", ") { StarterTexts.kindName(context, it) }
        return RoutineConfirmDialog.show(
            fm, action, plan.off.joinToString(",") { it.name },
            context.getString(R.string.routine_master_ask_title, names),
            if (plan.others == 0) context.getString(R.string.routine_master_off)
            else context.resources.getQuantityString(R.plurals.routine_master_ask, plan.others, plan.others),
            context.getString(R.string.routine_master_ask_yes),
        )
    }

    fun kinds(payload: String): List<StarterKind> =
        payload.split(',').mapNotNull { name -> StarterKind.values().firstOrNull { it.name == name } }

    /** Names what could not be switched on, as it needs a permission or is refused. */
    fun tellNeeded(context: Context, off: List<StarterKind>) {
        if (off.isEmpty()) return
        val names = off.joinToString(", ") { StarterTexts.kindName(context, it) }
        // a toast: the caller may just have told what was not saved
        AppMessages.showAsToast(context, AppMessage(context.getString(R.string.routine_master_needed, names),
            MessageKind.INFO, true, fixed = true))
    }
}
