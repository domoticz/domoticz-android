package nl.hnogames.domoticz.ui.sensors

import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.LifecycleOwner
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.HealthGroup
import nl.hnogames.domoticz.ui.sheet.AppBottomSheet

/** What a warning for [group] says is sent. */
internal fun healthData(group: HealthGroup): Int = when (group) {
    HealthGroup.ACTIVITY -> R.string.sensors_health_data_activity
    HealthGroup.SLEEP -> R.string.sensors_health_data_sleep
    HealthGroup.BODY -> R.string.sensors_health_data_body
    HealthGroup.MEDICAL -> R.string.sensors_health_data_medical
}

/**
 * The warning before health data goes to a server: what is sent, to which server, who sees it and how it is removed.
 * Only the button counts as yes. Health Connect's own question comes after it.
 */
class HealthWarningSheet : AppBottomSheet() {
    private var answered = false

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_permission, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<ImageView>(R.id.permission_icon).setImageResource(R.drawable.watch_24px)
        view.findViewById<TextView>(R.id.permission_title).setText(R.string.sensors_health_warning_title)
        view.findViewById<TextView>(R.id.permission_why).text =
            getString(
                R.string.sensors_health_warning_text, requireArguments().getString(ARG_NAME),
                getString(healthData(group())),
            )
        view.findViewById<TextView>(R.id.permission_denied).visibility = View.GONE
        view.findViewById<TextView>(R.id.permission_positive).apply {
            setText(R.string.sensors_warning_agree)
            setOnClickListener { answer(true) }
        }
        view.findViewById<TextView>(R.id.permission_negative).apply {
            setText(R.string.perm_not_now)
            setOnClickListener { answer(false) }
        }
    }

    private fun group(): HealthGroup {
        val id = requireArguments().getString(ARG_GROUP)
        return HealthGroup.values().first { it.id == id }
    }

    override fun onCancel(dialog: DialogInterface) {
        super.onCancel(dialog)
        answer(false)
    }

    private fun answer(agreed: Boolean) {
        if (answered) return
        answered = true
        val args = requireArguments()
        setFragmentResult(
            RESULT,
            bundleOf(
                AGREED to agreed, ARG_ID to args.getString(ARG_ID), ARG_NAME to args.getString(ARG_NAME),
                ARG_GROUP to args.getString(ARG_GROUP),
            ),
        )
        dismissAllowingStateLoss()
    }

    companion object {
        private const val RESULT = "health_warning_result"
        private const val TAG = "health_warning"
        private const val AGREED = "agreed"
        private const val ARG_ID = "server_id"
        private const val ARG_NAME = "server_name"
        private const val ARG_GROUP = "group"

        fun listen(
            fragments: FragmentManager, owner: LifecycleOwner,
            result: (Boolean, String, String, HealthGroup?) -> Unit,
        ) {
            fragments.setFragmentResultListener(RESULT, owner) { _, bundle ->
                val group = bundle.getString(ARG_GROUP)
                result(
                    bundle.getBoolean(AGREED),
                    bundle.getString(ARG_ID).orEmpty(),
                    bundle.getString(ARG_NAME).orEmpty(),
                    HealthGroup.values().firstOrNull { it.id == group },
                )
            }
        }

        fun show(fragments: FragmentManager, serverId: String, serverName: String, group: HealthGroup) {
            if (fragments.isStateSaved || fragments.findFragmentByTag(TAG) != null) return
            HealthWarningSheet().apply {
                arguments = bundleOf(ARG_ID to serverId, ARG_NAME to serverName, ARG_GROUP to group.id)
            }.show(fragments, TAG)
        }
    }
}
