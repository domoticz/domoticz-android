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
import nl.hnogames.domoticz.ui.sheet.AppBottomSheet

/**
 * The warning before the location of the phone goes to a server (Google Play policy): what is sent, to which server,
 * also while the app is closed. Only the button counts as yes.
 */
class LocationWarningSheet : AppBottomSheet() {
    private var answered = false

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_permission, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<ImageView>(R.id.permission_icon).setImageResource(R.drawable.my_location_24px)
        view.findViewById<TextView>(R.id.permission_title).setText(R.string.sensors_warning_title)
        view.findViewById<TextView>(R.id.permission_why).text =
            getString(R.string.sensors_warning_text, requireArguments().getString(ARG_NAME))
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
            bundleOf(AGREED to agreed, ARG_ID to args.getString(ARG_ID), ARG_NAME to args.getString(ARG_NAME)),
        )
        dismissAllowingStateLoss()
    }

    companion object {
        private const val RESULT = "location_warning_result"
        private const val TAG = "location_warning"
        private const val AGREED = "agreed"
        private const val ARG_ID = "server_id"
        private const val ARG_NAME = "server_name"

        fun listen(fragments: FragmentManager, owner: LifecycleOwner, result: (Boolean, String, String) -> Unit) {
            fragments.setFragmentResultListener(RESULT, owner) { _, bundle ->
                result(
                    bundle.getBoolean(AGREED),
                    bundle.getString(ARG_ID).orEmpty(),
                    bundle.getString(ARG_NAME).orEmpty(),
                )
            }
        }

        fun show(fragments: FragmentManager, serverId: String, serverName: String) {
            if (fragments.isStateSaved || fragments.findFragmentByTag(TAG) != null) return
            LocationWarningSheet().apply { arguments = bundleOf(ARG_ID to serverId, ARG_NAME to serverName) }
                .show(fragments, TAG)
        }
    }
}
