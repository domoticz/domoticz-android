package nl.hnogames.domoticz.ui.servers

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.location.LocationManagerCompat
import androidx.core.view.isVisible
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.ui.routines.StarterAddWifi
import nl.hnogames.domoticz.ui.routines.StarterDisplayText
import nl.hnogames.domoticz.utils.WifiReader

/**
 * The home networks of the form: a chip for each and the dialog that adds them, from the networks Android last saw or
 * typed. A name can always be typed; only the list needs the location permission, which [askLocation] asks for.
 */
internal class HomeWifiSection(
    private val context: Context,
    private val editorOf: () -> ServerEditorController,
    private val askLocation: () -> Unit,
) {
    private val editor get() = editorOf()
    private var dialog: AlertDialog? = null
    private var field: TextInputLayout? = null
    private var list: LinearLayout? = null
    private var help: TextView? = null
    private var fix: MaterialButton? = null

    fun renderChips(chips: ChipGroup) {
        val ssids = editor.draft.ssids
        // rebuilding would move the accessibility focus
        if (chips.tag == ssids) return
        chips.tag = ssids
        chips.removeAllViews()
        for (ssid in ssids) {
            chips.addView(Chip(chips.context).apply {
                val shown = StarterDisplayText.of(ssid)
                text = shown
                isCloseIconVisible = true
                closeIconContentDescription = context.getString(R.string.server_editor_network_remove, shown)
                // 48dp to remove: the icon and its padding
                val padding = (48 * resources.displayMetrics.density - closeIconSize) / 2
                closeIconStartPadding = padding
                closeIconEndPadding = padding
                chipEndPadding = 0f
                setOnCloseIconClickListener { editor.removeNetwork(ssid) }
            })
        }
    }

    /** Shows the dialog while [show] is true and the editor asks for a network. */
    fun renderDialog(show: Boolean) {
        if (!show || editor.step != EditorStep.ADD_NETWORK) return destroy()
        if (dialog == null) open()
        renderNetworks()
        val field = field ?: return
        val input = field.editText ?: return
        if (input.text.toString() != editor.networkName) {
            input.setText(editor.networkName)
            input.setSelection(input.text.length)
        }
        val error = when (editor.networkRefusal) {
            SsidRules.Refusal.EMPTY -> R.string.server_editor_required
            SsidRules.Refusal.UNKNOWN -> R.string.server_editor_network_unknown
            SsidRules.Refusal.DUPLICATE -> R.string.server_editor_network_duplicate
            null -> null
        }?.let { context.getString(it) }
        if (field.error?.toString() != error) field.error = error
    }

    /** The list of the dialog, read again at each render: access or the location switch can have changed. */
    private fun renderNetworks() {
        val list = list ?: return
        val help = help ?: return
        val fix = fix ?: return
        val snap = WifiReader.read(context, Feature.LOCAL_SSID)
        val location = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val servicesOff = location != null && !LocationManagerCompat.isLocationEnabled(location)
        val choices = NetworkChoices.of(snap.connectedRaw, snap.scanRaw, editor.draft.ssids)
        val message = when {
            !snap.locationGranted -> R.string.server_editor_networks_location
            servicesOff -> R.string.server_editor_networks_services
            !snap.wifiOn -> R.string.starter_add_wifi_off
            choices.isEmpty() -> R.string.server_editor_networks_none
            else -> null
        }
        help.isVisible = message != null
        message?.let { if (help.text.toString() != context.getString(it)) help.setText(it) }
        fix.isVisible = message != null && message != R.string.server_editor_networks_none
        when (message) {
            R.string.server_editor_networks_location -> {
                fix.setText(R.string.server_editor_allow)
                fix.setOnClickListener { askLocation() }
            }
            R.string.server_editor_networks_services -> {
                fix.setText(R.string.server_editor_networks_services_button)
                fix.setOnClickListener { openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }
            }
            R.string.starter_add_wifi_off -> {
                fix.setText(R.string.starter_add_wifi_off_button)
                fix.setOnClickListener { openSettings(StarterAddWifi.settingsAction(Build.VERSION.SDK_INT)) }
            }
        }
        val shown = if (servicesOff) emptyList() else choices
        // the rows stay while the names do: rebuilding would move the accessibility focus
        val names = shown.map { it.name }
        if (list.tag != names) {
            list.tag = names
            list.removeAllViews()
            for (choice in shown) list.addView(row(list.context, choice.name))
        }
        shown.forEachIndexed { index, choice ->
            val button = list.getChildAt(index) as MaterialButton
            val name = StarterDisplayText.of(choice.name)
            button.text = when {
                choice.connected && choice.added -> context.getString(R.string.server_editor_network_connected_added, name)
                choice.connected -> context.getString(R.string.server_editor_network_connected, name)
                choice.added -> context.getString(R.string.server_editor_network_added, name)
                else -> name
            }
            button.isEnabled = !choice.added
        }
    }

    private fun row(context: Context, ssid: String) =
        MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = (48 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { editor.pickNetwork(ssid) }
        }

    private fun openSettings(action: String) {
        try {
            context.startActivity(Intent(action))
        } catch (e: ActivityNotFoundException) {
            // nothing to open: the name can still be typed
        }
    }

    fun destroy() {
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        forget()
    }

    private fun forget() {
        dialog = null
        field = null
        list = null
        help = null
        fix = null
    }

    private fun open() {
        val builder = MaterialAlertDialogBuilder(context)
        val view = LayoutInflater.from(builder.context).inflate(R.layout.dialog_home_network, null)
        val layout: TextInputLayout = view.findViewById(R.id.network_name)
        val input = requireNotNull(layout.editText)
        input.setText(editor.networkName)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = editor.setNetworkName(s?.toString().orEmpty())
        })
        field = layout
        list = view.findViewById(R.id.network_list)
        help = view.findViewById(R.id.network_help)
        fix = view.findViewById(R.id.network_fix)
        dialog = builder.setTitle(R.string.server_editor_add_network)
            .setView(view)
            .setPositiveButton(R.string.server_editor_network_add, null)
            .setNegativeButton(R.string.server_editor_network_done, null)
            .create()
            .apply {
                setOnDismissListener {
                    forget()
                    if (editor.step == EditorStep.ADD_NETWORK) editor.dismiss()
                }
                show()
                // set after show: this one keeps the dialog open
                getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { editor.addNetwork() }
                getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { editor.closeNetworks() }
            }
    }
}
