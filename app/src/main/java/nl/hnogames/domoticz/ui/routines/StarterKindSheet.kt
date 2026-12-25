package nl.hnogames.domoticz.ui.routines

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.KindSwitchRules

/** What the kind settings sheet asks of the hub that shows it. */
interface StarterKindHost {
    fun isMasterOn(kind: StarterKind): Boolean
    fun requestMaster(kind: StarterKind, on: Boolean)
    fun requestPermission(kind: StarterKind)

    /** Whether "notify when it runs" is on for [kind]; only asked for kinds that have it (Wi-Fi, Bluetooth, beacon). */
    fun isNotifyOn(kind: StarterKind): Boolean

    fun setNotify(kind: StarterKind, on: Boolean)
}

/**
 * Settings of one kind: its master switch, the state of the permission it needs (with Fix), and a short help. Shown by the
 * hub in its child fragment manager; the hub owns the logic ([StarterKindHost]) and calls [refresh] when something changed.
 * The "notify when it runs" row is shown for the kinds that have one ([hasNotify]): Wi-Fi, Bluetooth, beacon and place.
 */
class StarterKindSheet : BottomSheetDialogFragment() {
    private val kind: StarterKind
        get() = StarterKind.valueOf(requireArguments().getString(ARG_KIND)!!)

    private fun host(): StarterKindHost? = parentFragment as? StarterKindHost

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_starter_kind, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<ImageView>(R.id.kind_icon).setImageResource(StarterKindUi.icon(kind))
        view.findViewById<TextView>(R.id.kind_title).setText(StarterKindUi.name(kind))
        view.findViewById<TextView>(R.id.kind_help).setText(StarterKindUi.help(kind))
        view.findViewById<MaterialButton>(R.id.kind_permission_fix).setOnClickListener { host()?.requestPermission(kind) }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    /** Shows the current master state and permission status. */
    fun refresh() {
        val view = view ?: return
        val master = view.findViewById<MaterialSwitch>(R.id.kind_master)
        val available = StarterKindUi.isAvailable(requireContext(), kind)
        val label = getString(if (available) StarterKindUi.masterLabel(kind) else R.string.starter_kind_unavailable)
        view.findViewById<TextView>(R.id.kind_master_label).text = label
        master.contentDescription = label + ", " + StarterTexts.kindName(requireContext(), kind)
        master.isEnabled = available
        master.setOnCheckedChangeListener(null)
        master.isChecked = host()?.isMasterOn(kind) == true
        master.setOnCheckedChangeListener { _, on -> host()?.requestMaster(kind, on) }

        val notifyRow = view.findViewById<View>(R.id.kind_notify_row)
        notifyRow.visibility = if (hasNotify(kind)) View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.kind_notify_title).setText(
            when (kind) {
                StarterKind.BLUETOOTH -> R.string.title_notification_bluetooth
                StarterKind.BEACON -> R.string.title_notification_beacon
                StarterKind.GEOFENCE -> R.string.title_notification_geofence
                else -> R.string.title_notification_wifi
            }
        )
        view.findViewById<TextView>(R.id.kind_notify_text).setText(
            when (kind) {
                StarterKind.BLUETOOTH -> R.string.description_notification_bluetooth
                StarterKind.BEACON -> R.string.description_notification_beacon
                StarterKind.GEOFENCE -> R.string.description_notification_geofence
                else -> R.string.description_notification_wifi
            }
        )
        view.findViewById<MaterialSwitch>(R.id.kind_notify).apply {
            setOnCheckedChangeListener(null)
            isChecked = host()?.isNotifyOn(kind) == true
            setOnCheckedChangeListener { _, on -> host()?.setNotify(kind, on) }
        }

        val feature = KindSwitchRules.featureOf(kind)
        val row = view.findViewById<View>(R.id.kind_permission_row)
        if (feature == null) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        val usable = PermissionGate.isUsable(requireContext(), feature)
        view.findViewById<TextView>(R.id.kind_permission_status).setText(if (usable) R.string.perm_status_allowed else R.string.perm_status_not_allowed)
        view.findViewById<View>(R.id.kind_permission_fix).visibility = if (usable) View.GONE else View.VISIBLE
    }

    companion object {
        private const val ARG_KIND = "kind"

        /** The kinds that can notify when a starter runs. */
        fun hasNotify(kind: StarterKind): Boolean = kind == StarterKind.WIFI || kind == StarterKind.BLUETOOTH || kind == StarterKind.BEACON || kind == StarterKind.GEOFENCE

        const val TAG = "trigger_kind_sheet"

        fun show(fm: FragmentManager, kind: StarterKind) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            StarterKindSheet().apply { arguments = bundleOf(ARG_KIND to kind.name) }.show(fm, TAG)
        }
    }
}
