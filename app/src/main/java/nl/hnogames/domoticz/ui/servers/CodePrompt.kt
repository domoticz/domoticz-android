package nl.hnogames.domoticz.ui.servers

import android.content.Context
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticzapi.Utils.TwoFactor

/** A dialog which asks for the two-factor code. The code is in no saved state: a rotation empties the field. */
class CodeDialog(context: Context, server: String, onCode: (String) -> Unit, onCancel: () -> Unit) {
    private val field = LayoutInflater.from(context).inflate(R.layout.dialog_sign_in_code, null) as TextInputLayout

    val dialog: AlertDialog = MaterialAlertDialogBuilder(context)
        .setTitle(R.string.sign_in_code_title)
        .setMessage(context.getString(R.string.sign_in_code_message, server))
        .setView(field)
        .setPositiveButton(R.string.sign_in_action, null)
        .setNegativeButton(R.string.cancel) { _, _ -> onCancel() }
        .setOnCancelListener { onCancel() }
        .create()

    init {
        dialog.setCanceledOnTouchOutside(false)
        // set after showing, so that a button press does not close the dialog by itself
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = field.editText?.text?.toString()?.trim().orEmpty()
                if (TwoFactor.isCode(code)) onCode(code)
                else field.error = context.getString(R.string.sign_in_code_hint)
            }
        }
    }

    /** Says what went wrong with the last code; null takes it back. */
    fun showError(message: CharSequence?) {
        field.error = message
    }

    fun setBusy(busy: Boolean) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !busy
    }
}

/** Shows the [CodeDialog] of a server form while its test waits for a code. */
class CodePrompt {
    private var shown: CodeDialog? = null

    fun render(context: Context, editor: ServerEditorController, server: String) {
        val ask = editor.codeAsk ?: return dismiss()
        if (shown != null) return
        val dialog = CodeDialog(context, server.ifBlank { editor.draft.remote.url }, { code ->
            dismiss()
            editor.submitCode(code)
        }, {
            shown = null
            editor.cancelCode()
        })
        shown = dialog
        dialog.dialog.show()
        if (ask.wrong) dialog.showError(context.getString(R.string.sign_in_code_wrong))
    }

    fun dismiss() {
        shown?.dialog?.dismiss()
        shown = null
    }
}
