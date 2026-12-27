package nl.hnogames.domoticz.ui.sensors

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.RemovalEnd
import nl.hnogames.domoticz.sensors.RemovalResult
import nl.hnogames.domoticz.ui.dialog.DialogFactory
import nl.hnogames.domoticz.ui.routines.RoutineConfirmDialog

/** "Remove from Domoticz" on a page: the question which names the devices, and what came of it. */
class RemovalFlow(private val activity: AppCompatActivity, private val changed: () -> Unit) {
    private val model = ViewModelProvider(activity)[RemovalViewModel::class.java]

    /** Blocks the page while working, so that no sensor can be turned on in between. */
    private var progress: DialogFactory.ProgressHandle? = null

    fun listen() {
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = working(false)
        })
        model.state.observe(activity) { state ->
            working(state == RemovalState.Working)
            when (state) {
                is RemovalState.Ask -> ask(state)
                is RemovalState.Done -> {
                    tell(state)
                    model.shown()
                    changed()
                }
                else -> Unit
            }
        }
    }

    fun start(sensor: PhoneSensor?) = model.ask(sensor)

    /** The answer to the question, from the page's listener. */
    fun confirmed(action: String): Boolean {
        if (action != QUESTION) return false
        model.confirm()
        changed()
        return true
    }

    private fun working(on: Boolean) {
        if (!on) {
            progress?.dismiss()
            progress = null
        } else if (progress == null) {
            progress = DialogFactory.progress(
                activity, activity.getString(R.string.sensors_remove), activity.getString(R.string.sensors_remove_working),
            )
        }
    }

    private fun ask(state: RemovalState.Ask) {
        val count = state.plan.devices.size
        val plan = state.plan
        if (count == 0 && (plan.unsure > 0 || (plan.gone.isEmpty() && !plan.entry))) {
            val kept = state.plan.unsure
            message(
                if (kept == 0) activity.getString(R.string.sensors_remove_none)
                else activity.resources.getQuantityString(R.plurals.sensors_remove_kept, kept, kept),
            )
            model.shown()
            return
        }
        val question = when {
            count > 0 -> listOfNotNull(
                activity.resources.getQuantityString(R.plurals.sensors_remove_question, count, count, state.server),
                plan.devices.joinToString("\n") { it.name },
                activity.getString(R.string.sensors_remove_entry_too).takeIf { plan.entry },
            ).joinToString("\n\n")
            plan.gone.isNotEmpty() -> activity.getString(R.string.sensors_remove_gone, state.server)
            else -> activity.getString(R.string.sensors_remove_entry, state.server)
        }
        // shown once: a rotation keeps the dialog itself
        val up = RoutineConfirmDialog.show(
            activity.supportFragmentManager, QUESTION, "", activity.getString(R.string.sensors_remove),
            question,
            activity.getString(R.string.sensors_remove_confirm), freshOnly = true,
        )
        if (up) model.shown()
    }

    private fun tell(done: RemovalState.Done) {
        val result: RemovalResult? = done.result
        if (result == null) {
            message(activity.getString(R.string.sensors_remove_busy))
            return
        }
        val resources = activity.resources
        val text = listOfNotNull(
            when (result.end) {
                RemovalEnd.DONE -> null
                RemovalEnd.NO_RIGHTS -> activity.getString(R.string.sensors_remove_rights)
                RemovalEnd.SIGN_IN -> activity.getString(R.string.sensors_remove_sign_in)
                RemovalEnd.NO_CONNECTION -> activity.getString(R.string.sensors_remove_no_connection)
                RemovalEnd.FAILED -> activity.getString(R.string.sensors_remove_failed)
                RemovalEnd.DOUBTFUL -> activity.getString(R.string.sensors_remove_doubtful)
            },
            result.removed.takeIf { it > 0 }
                ?.let { resources.getQuantityString(R.plurals.sensors_removed, it, it) },
            activity.getString(R.string.sensors_remove_entry_done).takeIf { result.entry },
            activity.getString(R.string.sensors_remove_entry_kept).takeIf { result.entryKept },
            result.kept.takeIf { it > 0 }
                ?.let { resources.getQuantityString(R.plurals.sensors_remove_kept, it, it) },
        )
        message(
            listOfNotNull(
                text.joinToString("\n").ifEmpty { activity.getString(R.string.sensors_remove_none) },
                done.off?.let(activity::getString),
            ).joinToString("\n"),
        )
    }

    /** A dialog which survives a rotation, as the text can be long and has to be read at any text size. */
    private fun message(text: String) =
        RoutineConfirmDialog.notice(activity.supportFragmentManager, activity.getString(R.string.sensors_remove), text)

    companion object {
        const val QUESTION = "sensors_remove"
    }
}
