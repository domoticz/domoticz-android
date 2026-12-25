package nl.hnogames.domoticz.ui.servers

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.routines.StarterDisplayText

/**
 * The home networks of the form: a chip for each and the dialog that adds one. A name can always be typed;
 * [askCurrent] is the only thing that needs a permission.
 */
internal class HomeWifiSection(
    private val context: Context,
    private val editorOf: () -> ServerEditorController,
    private val askCurrent: () -> Unit,
) {
    private val editor get() = editorOf()
    private var dialog: AlertDialog? = null
    private var field: TextInputLayout? = null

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

    fun destroy() {
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        dialog = null
        field = null
    }

    private fun open() {
        val builder = MaterialAlertDialogBuilder(context)
        val layout = TextInputLayout(builder.context).apply { hint = context.getString(R.string.server_editor_network_name) }
        val input = TextInputEditText(layout.context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            isSaveEnabled = false
        }
        layout.addView(input)
        input.setText(editor.networkName)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = editor.setNetworkName(s?.toString().orEmpty())
        })
        val side = (24 * context.resources.displayMetrics.density).toInt()
        val frame = FrameLayout(builder.context).apply {
            setPadding(side, side / 3, side, 0)
            addView(layout)
        }
        field = layout
        dialog = builder.setTitle(R.string.server_editor_add_network)
            .setView(frame)
            .setPositiveButton(R.string.server_editor_network_add, null)
            .setNeutralButton(R.string.server_editor_current_network, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
            .apply {
                setOnDismissListener {
                    dialog = null
                    field = null
                    if (editor.step == EditorStep.ADD_NETWORK) editor.dismiss()
                }
                show()
                // set after show: these two keep the dialog open
                getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { editor.addNetwork() }
                getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { askCurrent() }
            }
    }
}
