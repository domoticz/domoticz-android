package nl.hnogames.domoticz.ui.dialog

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import java.util.function.Consumer
import java.util.function.IntConsumer
import java.util.function.Predicate

/**
 * The one place that builds the app's dialogs: Material 3 ([MaterialAlertDialogBuilder]), styled by the
 * theme's AlertDialogTheme. All methods are static for Java callers, callbacks are [Runnable] / java.util.function
 * types, and every dialog is cancelable unless stated otherwise. Methods return the (already shown) dialog.
 *
 * `negative = null` (or 0 for the @StringRes overloads) leaves out the negative button.
 */
object DialogFactory {

    /** Handle for a blocking progress dialog. */
    class ProgressHandle internal constructor(private val dialog: AlertDialog, private val text: TextView) {
        fun setMessage(message: CharSequence?) {
            text.text = message
        }

        fun dismiss() {
            if (dialog.isShowing) dialog.dismiss()
        }
    }

    // ---- confirm ----------------------------------------------------------------------------------

    /** Title, message, positive and optional negative button. [onCancel] runs on negative or back/outside dismissal. */
    @JvmStatic
    @JvmOverloads
    fun confirm(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        onConfirm: Runnable?,
        onCancel: Runnable? = null,
        cancelable: Boolean = true,
    ): AlertDialog {
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(cancelable)
            .setPositiveButton(positive) { _, _ -> onConfirm?.run() }
        if (negative != null) builder.setNegativeButton(negative) { _, _ -> onCancel?.run() }
        if (onCancel != null) builder.setOnCancelListener { onCancel.run() }
        return builder.show()
    }

    @JvmStatic
    @JvmOverloads
    fun confirm(
        context: Context,
        @StringRes title: Int,
        message: CharSequence?,
        @StringRes positive: Int,
        @StringRes negative: Int,
        onConfirm: Runnable?,
        onCancel: Runnable? = null,
        cancelable: Boolean = true,
    ): AlertDialog = confirm(
        context, context.getString(title), message, context.getString(positive),
        if (negative != 0) context.getString(negative) else null, onConfirm, onCancel, cancelable,
    )

    // ---- message ----------------------------------------------------------------------------------

    /**
     * Title, message and one button. With [scrollable] the message is a scrolling, auto-linked text
     * (long info texts); otherwise it is the standard dialog message.
     */
    @JvmStatic
    @JvmOverloads
    fun message(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        positive: CharSequence,
        onDismiss: Runnable? = null,
        scrollable: Boolean = false,
    ): AlertDialog {
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setPositiveButton(positive) { _, _ -> onDismiss?.run() }
        if (onDismiss != null) builder.setOnCancelListener { onDismiss.run() }
        if (scrollable) {
            val view = LayoutInflater.from(builder.context).inflate(R.layout.dialog_message, null)
            view.findViewById<TextView>(R.id.dialog_message_text).text = message
            builder.setView(view)
        } else {
            builder.setMessage(message)
        }
        return builder.show()
    }

    @JvmStatic
    @JvmOverloads
    fun message(
        context: Context,
        @StringRes title: Int,
        message: CharSequence?,
        @StringRes positive: Int,
        onDismiss: Runnable? = null,
        scrollable: Boolean = false,
    ): AlertDialog = message(context, context.getString(title), message, context.getString(positive), onDismiss, scrollable)

    // ---- lists ------------------------------------------------------------------------------------

    /** Plain list: tapping an entry reports its index and closes the dialog. */
    @JvmStatic
    fun list(context: Context, title: CharSequence?, items: List<CharSequence>, onSelect: IntConsumer): AlertDialog =
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setItems(items.toTypedArray()) { _, which -> onSelect.accept(which) }
            .show()

    /** Radio list ([checked] = -1 for none); the choice is reported when the positive button is pressed. */
    @JvmStatic
    @JvmOverloads
    fun singleChoice(
        context: Context,
        title: CharSequence?,
        items: List<CharSequence>,
        checked: Int,
        positive: CharSequence,
        negative: CharSequence?,
        onSelect: IntConsumer,
        onCancel: Runnable? = null,
    ): AlertDialog {
        var selected = checked
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setSingleChoiceItems(items.toTypedArray(), checked) { dialog, which ->
                selected = which
                (dialog as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
            }
            .setPositiveButton(positive) { _, _ -> if (selected >= 0) onSelect.accept(selected) }
        if (negative != null) builder.setNegativeButton(negative) { _, _ -> onCancel?.run() }
        if (onCancel != null) builder.setOnCancelListener { onCancel.run() }
        val dialog = builder.create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = selected >= 0 }
        dialog.show()
        return dialog
    }

    /** Checkbox list; [checked] is the initial state, the final state is reported on positive. */
    @JvmStatic
    @JvmOverloads
    fun multiChoice(
        context: Context,
        title: CharSequence?,
        items: List<CharSequence>,
        checked: BooleanArray,
        positive: CharSequence,
        negative: CharSequence?,
        onConfirm: Consumer<BooleanArray>,
        onCancel: Runnable? = null,
    ): AlertDialog {
        val state = checked.copyOf()
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMultiChoiceItems(items.toTypedArray(), state) { _, which, isChecked -> state[which] = isChecked }
            .setPositiveButton(positive) { _, _ -> onConfirm.accept(state.copyOf()) }
        if (negative != null) builder.setNegativeButton(negative) { _, _ -> onCancel?.run() }
        if (onCancel != null) builder.setOnCancelListener { onCancel.run() }
        return builder.show()
    }

    // ---- input ------------------------------------------------------------------------------------

    /**
     * One outlined text field. The keyboard opens automatically. With a [validator] the positive button
     * stays disabled until it accepts the current text. [inputType] is an android.text.InputType mask.
     */
    @JvmStatic
    @JvmOverloads
    fun input(
        context: Context,
        title: CharSequence?,
        hint: CharSequence?,
        prefill: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        onResult: Consumer<String>,
        validator: Predicate<CharSequence>? = null,
        inputType: Int = InputType.TYPE_CLASS_TEXT,
    ): AlertDialog = showInput(context, title, hint, prefill, positive, negative, onResult, validator, inputType, false)

    /** Like [input] for a password: masked text with a show/hide toggle. */
    @JvmStatic
    @JvmOverloads
    fun password(
        context: Context,
        title: CharSequence?,
        hint: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        onResult: Consumer<String>,
        validator: Predicate<CharSequence>? = null,
    ): AlertDialog = showInput(
        context, title, hint, null, positive, negative, onResult, validator,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, true,
    )

    private fun showInput(
        context: Context,
        title: CharSequence?,
        hint: CharSequence?,
        prefill: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        onResult: Consumer<String>,
        validator: Predicate<CharSequence>?,
        inputType: Int,
        password: Boolean,
    ): AlertDialog {
        val builder = MaterialAlertDialogBuilder(context).setTitle(title)
        val view = LayoutInflater.from(builder.context).inflate(R.layout.dialog_input, null)
        val layout = view.findViewById<TextInputLayout>(R.id.dialog_input_layout)
        val edit = view.findViewById<TextInputEditText>(R.id.dialog_input_edit)
        layout.hint = hint
        if (password) layout.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        edit.inputType = inputType
        if (prefill != null) {
            edit.setText(prefill)
            edit.setSelection(edit.length())
        }
        builder.setView(view)
            .setPositiveButton(positive) { _, _ -> onResult.accept(edit.text?.toString().orEmpty()) }
        if (negative != null) builder.setNegativeButton(negative, null)
        val dialog = builder.create()

        fun validate() {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = validator?.test(edit.text ?: "") ?: true
        }
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = validate()
        })
        dialog.setOnShowListener {
            dialog.window?.let { w ->
                // shrink above the keyboard instead of being covered by it
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                edit.requestFocus()
                WindowInsetsControllerCompat(w, edit).show(WindowInsetsCompat.Type.ime())
            }
            validate()
        }
        dialog.show()
        return dialog
    }

    // ---- progress ---------------------------------------------------------------------------------

    /** Blocking spinner with a message; call [ProgressHandle.dismiss] when done. Not cancelable by default. */
    @JvmStatic
    @JvmOverloads
    fun progress(context: Context, title: CharSequence?, message: CharSequence?, cancelable: Boolean = false): ProgressHandle {
        val builder = MaterialAlertDialogBuilder(context).setTitle(title).setCancelable(cancelable)
        val view = LayoutInflater.from(builder.context).inflate(R.layout.dialog_progress, null)
        val text = view.findViewById<TextView>(R.id.dialog_progress_text)
        text.text = message
        val dialog = builder.setView(view).show()
        return ProgressHandle(dialog, text)
    }
}
