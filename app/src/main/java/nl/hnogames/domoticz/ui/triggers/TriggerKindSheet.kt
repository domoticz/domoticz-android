package nl.hnogames.domoticz.ui.triggers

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
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerSwitchRules

/** What the kind settings sheet asks of the hub that shows it. */
interface TriggerKindHost {
    fun isMasterOn(kind: TriggerKind): Boolean
    fun requestMaster(kind: TriggerKind, on: Boolean)
    fun requestPermission(kind: TriggerKind)

    /** Whether "notify when it runs" is on for [kind]; only asked for kinds that have it (Wi-Fi, Bluetooth, beacon). */
    fun isNotifyOn(kind: TriggerKind): Boolean

    fun setNotify(kind: TriggerKind, on: Boolean)
}

/**
 * Settings of one kind: its master switch, the state of the permission it needs (with Fix), and a short help. Shown by the
 * hub in its child fragment manager; the hub owns the logic ([TriggerKindHost]) and calls [refresh] when something changed.
 * The "notify when it runs" row is shown for the kinds that have one ([hasNotify]): Wi-Fi, Bluetooth, beacon and place.
 */
class TriggerKindSheet : BottomSheetDialogFragment() {
    private val kind: TriggerKind
        get() = TriggerKind.valueOf(requireArguments().getString(ARG_KIND)!!)

    private fun host(): TriggerKindHost? = parentFragment as? TriggerKindHost

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_trigger_kind, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<ImageView>(R.id.kind_icon).setImageResource(TriggerKindUi.icon(kind))
        view.findViewById<TextView>(R.id.kind_title).setText(TriggerKindUi.name(kind))
        view.findViewById<TextView>(R.id.kind_help).setText(TriggerKindUi.help(kind))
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
        master.contentDescription = getString(R.string.trigger_kind_master) + ", " + TriggerTexts.kindName(requireContext(), kind)
        master.setOnCheckedChangeListener(null)
        master.isChecked = host()?.isMasterOn(kind) == true
        master.setOnCheckedChangeListener { _, on -> host()?.requestMaster(kind, on) }

        val notifyRow = view.findViewById<View>(R.id.kind_notify_row)
        notifyRow.visibility = if (hasNotify(kind)) View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.kind_notify_title).setText(
            when (kind) {
                TriggerKind.BLUETOOTH -> R.string.title_notification_bluetooth
                TriggerKind.BEACON -> R.string.title_notification_beacon
                TriggerKind.GEOFENCE -> R.string.title_notification_geofence
                else -> R.string.title_notification_wifi
            }
        )
        view.findViewById<TextView>(R.id.kind_notify_text).setText(
            when (kind) {
                TriggerKind.BLUETOOTH -> R.string.description_notification_bluetooth
                TriggerKind.BEACON -> R.string.description_notification_beacon
                TriggerKind.GEOFENCE -> R.string.description_notification_geofence
                else -> R.string.description_notification_wifi
            }
        )
        view.findViewById<MaterialSwitch>(R.id.kind_notify).apply {
            setOnCheckedChangeListener(null)
            isChecked = host()?.isNotifyOn(kind) == true
            setOnCheckedChangeListener { _, on -> host()?.setNotify(kind, on) }
        }

        val feature = TriggerSwitchRules.featureOf(kind)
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

        /** The kinds that can notify when a trigger runs. */
        fun hasNotify(kind: TriggerKind): Boolean = kind == TriggerKind.WIFI || kind == TriggerKind.BLUETOOTH || kind == TriggerKind.BEACON || kind == TriggerKind.GEOFENCE

        const val TAG = "trigger_kind_sheet"

        fun show(fm: FragmentManager, kind: TriggerKind) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            TriggerKindSheet().apply { arguments = bundleOf(ARG_KIND to kind.name) }.show(fm, TAG)
        }
    }
}
