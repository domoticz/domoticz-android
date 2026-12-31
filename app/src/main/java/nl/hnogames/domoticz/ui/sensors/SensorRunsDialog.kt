package nl.hnogames.domoticz.ui.sensors

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.text.format.DateUtils
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.fragment.app.FragmentManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.RunEnd
import nl.hnogames.domoticz.sensors.RunEntry
import nl.hnogames.domoticz.sensors.RunJournal
import nl.hnogames.domoticz.sensors.RunTrigger
import nl.hnogames.domoticz.sensors.SensorResult

/** The last runs of the sensors, newest first. Read again when the dialog is made again. */
class SensorRunsDialog : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val runs = RunJournal.of(context).runs().asReversed()
        val text = if (runs.isEmpty()) {
            context.getString(R.string.sensors_runs_none)
        } else {
            runs.joinToString("\n\n") { describe(context, it) }
        }
        return MaterialAlertDialogBuilder(context)
            .setTitle(R.string.sensors_runs)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .create()
    }

    private fun describe(context: Context, run: RunEntry): String {
        val time = DateUtils.formatDateTime(
            context, run.at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
        )
        val lines = ArrayList<String>()
        lines += time + " \u00b7 " + context.getString(trigger(run.trigger))
        val end = run.end
        if (end == null) {
            lines += context.getString(R.string.sensors_run_unfinished)
        } else {
            lines += result(end.result)?.let { context.getString(it) } ?: end.result
            if (end.partHeld) lines += context.getString(R.string.sensors_run_part_held)
            lines += context.getString(R.string.sensors_run_counts, end.due, end.sent, end.left, end.millis / 1000)
            end.stop?.let { lines += context.getString(R.string.sensors_run_stopped, it) }
        }
        if (run.paused) lines += context.getString(R.string.sensors_free_only)
        val phone = run.phone
        lines += context.getString(
            if (phone.unrestricted) R.string.sensors_run_unrestricted else R.string.sensors_run_optimised,
        )
        if (phone.doze) lines += context.getString(R.string.sensors_run_doze)
        phone.bucket?.let { lines += context.getString(R.string.sensors_run_bucket, it) }
        return lines.joinToString("\n")
    }

    private fun trigger(trigger: RunTrigger) = when (trigger) {
        RunTrigger.PERIODIC -> R.string.sensors_run_periodic
        RunTrigger.CHANGE -> R.string.sensors_run_change
        RunTrigger.SEND_NOW -> R.string.sensors_send_now
        RunTrigger.SOON -> R.string.sensors_run_soon
        RunTrigger.CHARGING -> R.string.sensors_run_charging
        RunTrigger.RETRY -> R.string.sensors_run_retry
    }

    /** Null for a word of another version. */
    private fun result(result: String): Int? = when (result) {
        RunEnd.NOTHING_NEW -> R.string.sensors_run_nothing_new
        RunEnd.NO_SENSORS -> R.string.sensors_run_no_sensors
        RunEnd.WAITING -> R.string.sensors_run_waiting
        RunEnd.HELD_BACK -> R.string.sensors_run_held
        RunEnd.INTERRUPTED -> R.string.sensors_run_interrupted
        RunEnd.ERROR -> R.string.sensors_run_error
        else -> when (SensorResult.values().firstOrNull { it.name == result }) {
            SensorResult.OK -> R.string.sensors_run_ok
            SensorResult.DEVICES_MISSING -> R.string.sensors_run_missing
            SensorResult.SIGN_IN -> R.string.sensors_run_sign_in
            SensorResult.NO_RIGHTS, SensorResult.NO_SWITCH_RIGHTS -> R.string.sensors_run_no_rights
            SensorResult.NO_CONNECTION -> R.string.sensors_run_no_connection
            SensorResult.EXISTING_PHONE -> R.string.sensors_run_existing
            SensorResult.SERVER_GONE -> R.string.sensors_banner_server_gone
            SensorResult.LOCAL_NETWORK -> R.string.sensors_banner_local_network
            SensorResult.REFUSED -> R.string.sensors_banner_refused
            SensorResult.FAILED -> R.string.sensors_run_error
            SensorResult.HARDWARE_UNKNOWN -> R.string.sensors_run_hardware
            SensorResult.REDIRECTED -> R.string.sensors_run_redirected
            null -> null
        }
    }

    companion object {
        private const val TAG = "SensorRunsDialog"

        fun show(manager: FragmentManager) {
            if (manager.isStateSaved || manager.findFragmentByTag(TAG) != null) return
            SensorRunsDialog().show(manager, TAG)
        }
    }
}
