package nl.hnogames.domoticz.ui.dialog

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import java.util.function.BiConsumer
import java.util.function.Consumer
import java.util.function.IntConsumer
import java.util.function.Predicate

/**
 * The one place that builds the app's dialogs: Material 3 ([MaterialAlertDialogBuilder]), styled by the
 * theme's AlertDialogTheme. All methods are static for Java callers, callbacks are [Runnable] / java.util.function
 * types, and every dialog is cancelable unless stated otherwise.
 *
 * Every method returns the dialog **already shown**, except when the host activity is finishing or
 * destroyed (or the window token is gone): then nothing is shown and the dialog is returned unshown, so
 * check [AlertDialog.isShowing] if it matters. A shown dialog is dismissed automatically when the
 * host activity (if it is a LifecycleOwner) is destroyed.
 *
 * Threading: every method here (including safeShow) must be called on the main thread.
 * Only [ProgressHandle] is thread-safe.
 *
 * The factory owns the dialog's OnShow and OnDismiss listeners (OnShow for button state, OnDismiss to
 * unregister the lifecycle observer). Do not set your own on the returned dialog: it would replace ours
 * (harmless for the lifecycle observer, which only acts on a showing dialog, but the factory's
 * show-time setup would be lost); use the onCancel/onClose parameters instead.
 *
 * `negative = null` (or 0 for the @StringRes overloads) leaves out the negative button.
 * [icon] (optional, @DrawableRes) is shown in the title area; 0 = none.
 */
object DialogFactory {

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun activityOf(context: Context): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    private fun isGone(activity: Activity?) = activity != null && (activity.isFinishing || activity.isDestroyed)

    /** Icon drawable tinted with colorOnSurfaceVariant of the dialog context, so it reads on any dialog surface. */
    private fun tintedIcon(context: Context, @DrawableRes icon: Int): Drawable? {
        val d = AppCompatResources.getDrawable(context, icon)?.mutate() ?: return null
        val tv = TypedValue()
        if (!context.theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurfaceVariant, tv, true)) return d
        val color = if (tv.resourceId != 0) ContextCompat.getColor(context, tv.resourceId) else tv.data
        val wrapped = DrawableCompat.wrap(d).mutate()
        DrawableCompat.setTint(wrapped, color)
        return wrapped
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    /**
     * Shows [dialog] unless the activity behind [context] is finishing/destroyed; swallows a BadTokenException
     * (window gone). While shown, an activity that is a LifecycleOwner dismisses it on ON_DESTROY.
     * [onShow] runs once the dialog is shown. Returns the dialog (unshown on failure).
     * Main thread only. Overwrites the dialog's OnShow/OnDismiss listeners (see class docs).
     */
    internal fun safeShow(dialog: AlertDialog, context: Context, onShow: (() -> Unit)? = null): AlertDialog {
        val activity = activityOf(context)
        if (isGone(activity)) return dialog
        val lifecycle = (activity as? LifecycleOwner)?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY && dialog.isShowing) dialog.dismiss()
        }
        dialog.setOnShowListener { onShow?.invoke() }
        dialog.setOnDismissListener { lifecycle?.removeObserver(observer) }
        try {
            lifecycle?.addObserver(observer)
            dialog.show()
        } catch (e: WindowManager.BadTokenException) {
            lifecycle?.removeObserver(observer)
        }
        return dialog
    }

    /** Handle for a blocking progress dialog; safe to use from any thread and after the activity is gone. */
    class ProgressHandle internal constructor(
        private val dialog: AlertDialog,
        private val text: TextView,
        private val activity: Activity?,
    ) {
        fun setMessage(message: CharSequence?) = onMain {
            if (!isGone(activity)) text.text = message
        }

        fun dismiss() = onMain {
            if (dialog.isShowing && activity?.isDestroyed != true) {
                try {
                    dialog.dismiss()
                } catch (e: IllegalArgumentException) {
                    // the window is already detached
                }
            }
        }
    }

    /**
     * A dialog that is built but not shown, with the setup that has to run once it is shown (button state, keyboard). The factory's show methods
     * pass both to [safeShow]; a DialogFragment returns [forFragment] from onCreateDialog and lets the fragment manager show it.
     */
    class Built internal constructor(internal val dialog: AlertDialog, internal val onShow: (() -> Unit)?) {
        /** The dialog with its show-time setup attached; shown by the caller. */
        fun forFragment(): AlertDialog {
            dialog.setOnShowListener { onShow?.invoke() }
            return dialog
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
        @DrawableRes icon: Int = 0,
    ): AlertDialog {
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(cancelable)
            .setPositiveButton(positive) { _, _ -> onConfirm?.run() }
        if (icon != 0) builder.setIcon(tintedIcon(builder.context, icon))
        if (negative != null) builder.setNegativeButton(negative) { _, _ -> onCancel?.run() }
        if (onCancel != null) builder.setOnCancelListener { onCancel.run() }
        return safeShow(builder.create(), context)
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
        @DrawableRes icon: Int = 0,
    ): AlertDialog = confirm(
        context, context.getString(title), message, context.getString(positive),
        if (negative != 0) context.getString(negative) else null, onConfirm, onCancel, cancelable, icon,
    )

    @JvmStatic
    @JvmOverloads
    fun confirm(
        context: Context,
        @StringRes title: Int,
        @StringRes message: Int,
        @StringRes positive: Int,
        @StringRes negative: Int,
        onConfirm: Runnable?,
        onCancel: Runnable? = null,
        cancelable: Boolean = true,
        @DrawableRes icon: Int = 0,
    ): AlertDialog = confirm(
        context, title, context.getString(message), positive, negative, onConfirm, onCancel, cancelable, icon,
    )

    // ---- message ----------------------------------------------------------------------------------

    /**
     * Title, message and one button. With [scrollable] the message is a scrolling, auto-linked text
     * (long info texts); otherwise it is the standard dialog message. [onClose] runs when the dialog is
     * closed by the positive button or cancelled (back / outside tap); it runs once, never both.
     */
    @JvmStatic
    @JvmOverloads
    fun message(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        positive: CharSequence,
        onClose: Runnable? = null,
        scrollable: Boolean = false,
        @DrawableRes icon: Int = 0,
    ): AlertDialog {
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setPositiveButton(positive) { _, _ -> onClose?.run() }
        if (icon != 0) builder.setIcon(tintedIcon(builder.context, icon))
        if (onClose != null) builder.setOnCancelListener { onClose.run() }
        if (scrollable) {
            val view = LayoutInflater.from(builder.context).inflate(R.layout.dialog_message, null)
            view.findViewById<TextView>(R.id.dialog_message_text).text = message
            builder.setView(view)
        } else {
            builder.setMessage(message)
        }
        return safeShow(builder.create(), context)
    }

    @JvmStatic
    @JvmOverloads
    fun message(
        context: Context,
        @StringRes title: Int,
        message: CharSequence?,
        @StringRes positive: Int,
        onClose: Runnable? = null,
        scrollable: Boolean = false,
        @DrawableRes icon: Int = 0,
    ): AlertDialog = message(context, context.getString(title), message, context.getString(positive), onClose, scrollable, icon)

    @JvmStatic
    @JvmOverloads
    fun message(
        context: Context,
        @StringRes title: Int,
        @StringRes message: Int,
        @StringRes positive: Int,
        onClose: Runnable? = null,
        scrollable: Boolean = false,
        @DrawableRes icon: Int = 0,
    ): AlertDialog = message(context, title, context.getString(message), positive, onClose, scrollable, icon)

    // ---- lists ------------------------------------------------------------------------------------

    /** Plain list: tapping an entry reports its index and closes the dialog. */
    @JvmStatic
    fun list(context: Context, title: CharSequence?, items: List<CharSequence>, onSelect: IntConsumer): AlertDialog =
        safeShow(
            MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setItems(items.toTypedArray()) { _, which -> onSelect.accept(which) }
                .create(),
            context,
        )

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
        return safeShow(dialog, context) { dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = selected >= 0 }
    }

    /**
     * Radio list with an immediate pick: tapping an entry reports its index and closes the dialog, no
     * buttons. [checked] (-1 for none) only marks the current entry.
     */
    @JvmStatic
    fun singleChoiceImmediate(
        context: Context,
        title: CharSequence?,
        items: List<CharSequence>,
        checked: Int,
        onSelect: IntConsumer,
    ): AlertDialog = safeShow(buildSingleChoiceImmediate(context, title, items, checked, onSelect).dialog, context)

    /** The unshown dialog of [singleChoiceImmediate]. */
    fun buildSingleChoiceImmediate(
        context: Context,
        title: CharSequence?,
        items: List<CharSequence>,
        checked: Int,
        onSelect: IntConsumer,
    ): Built = Built(
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setSingleChoiceItems(items.toTypedArray(), checked) { dialog, which ->
                dialog.dismiss()
                onSelect.accept(which)
            }
            .create(),
        null,
    )

    /**
     * Checkbox list without buttons: every toggle is reported at once through [onToggle] (index, checked);
     * the dialog closes on back / outside tap. [checked] is the initial state.
     */
    @JvmStatic
    fun multiChoiceLive(
        context: Context,
        title: CharSequence?,
        items: List<CharSequence>,
        checked: BooleanArray,
        onToggle: BiConsumer<Int, Boolean>,
    ): AlertDialog = safeShow(
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMultiChoiceItems(items.toTypedArray(), checked.copyOf()) { _, which, isChecked -> onToggle.accept(which, isChecked) }
            .create(),
        context,
    )

    /** [size] flags with the given [indices] set (null = none); out-of-range indices are ignored. */
    @JvmStatic
    fun toChecked(size: Int, indices: Array<Int>?): BooleanArray {
        val checked = BooleanArray(size)
        indices?.forEach { if (it in 0 until size) checked[it] = true }
        return checked
    }

    /** Indices of the set flags, in ascending order (empty array if none). */
    @JvmStatic
    fun checkedIndices(checked: BooleanArray): Array<Int> =
        checked.indices.filter { checked[it] }.toTypedArray()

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
        val built = buildMultiChoice(context, title, items, checked.copyOf(), positive, negative, 0, onConfirm, onCancel)
        return safeShow(built.dialog, context, built.onShow)
    }

    /**
     * The unshown dialog of [multiChoice]. [state] is the live state: the dialog changes it in place, so a caller can save it. The positive
     * button is disabled while fewer than [minChecked] entries are checked ([MultiChoiceRule]).
     */
    fun buildMultiChoice(
        context: Context,
        title: CharSequence?,
        items: List<CharSequence>,
        state: BooleanArray,
        positive: CharSequence,
        negative: CharSequence?,
        minChecked: Int,
        onConfirm: Consumer<BooleanArray>,
        onCancel: Runnable? = null,
    ): Built {
        var dialogRef: AlertDialog? = null
        fun updateOk() {
            dialogRef?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = MultiChoiceRule.canConfirm(state, minChecked)
        }
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMultiChoiceItems(items.toTypedArray(), state) { _, which, isChecked ->
                state[which] = isChecked
                updateOk()
            }
            .setPositiveButton(positive) { _, _ -> onConfirm.accept(state.copyOf()) }
        if (negative != null) builder.setNegativeButton(negative) { _, _ -> onCancel?.run() }
        if (onCancel != null) builder.setOnCancelListener { onCancel.run() }
        val dialog = builder.create()
        dialogRef = dialog
        return Built(dialog) { updateOk() }
    }

    // ---- input ------------------------------------------------------------------------------------

    /**
     * One outlined text field with an optional [message] above it. The keyboard opens automatically. With a [validator] the positive button
     * stays disabled until it accepts the current text; the IME Done key submits like the positive button
     * (when the validator passes). [inputType] is an android.text.InputType mask. [onCancel] runs on the
     * negative button or back/outside dismissal.
     */
    @JvmStatic
    @JvmOverloads
    fun input(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        hint: CharSequence?,
        prefill: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        onResult: Consumer<String>,
        validator: Predicate<CharSequence>? = null,
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        onCancel: Runnable? = null,
        errorFor: ((Context, CharSequence) -> String?)? = null,
    ): AlertDialog {
        val built = buildText(context, title, message, hint, prefill, positive, negative, onResult, validator, inputType, onCancel, errorFor)
        return safeShow(built.dialog, context, built.onShow)
    }

    /** The unshown dialog of [input]. */
    fun buildText(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        hint: CharSequence?,
        prefill: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        onResult: Consumer<String>,
        validator: Predicate<CharSequence>? = null,
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        onCancel: Runnable? = null,
        errorFor: ((Context, CharSequence) -> String?)? = null,
    ): Built = buildInput(context, title, message, hint, prefill, positive, negative, onResult, validator, inputType, false, onCancel, errorFor)

    /** Like [input] for a password: masked text with a show/hide toggle. */
    @JvmStatic
    @JvmOverloads
    fun password(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        hint: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        onResult: Consumer<String>,
        validator: Predicate<CharSequence>? = null,
        onCancel: Runnable? = null,
    ): AlertDialog {
        val built = buildPassword(context, title, message, hint, positive, negative, onResult, validator, onCancel)
        return safeShow(built.dialog, context, built.onShow)
    }

    /** The unshown dialog of [password]. */
    fun buildPassword(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        hint: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        onResult: Consumer<String>,
        validator: Predicate<CharSequence>? = null,
        onCancel: Runnable? = null,
    ): Built = buildInput(
        context, title, message, hint, null, positive, negative, onResult, validator,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, true, onCancel, null,
    )

    /**
     * A number field in [min]..[max]: the positive button and the IME Done key act only on a valid number, and an invalid text shows its
     * reason inline (see [NumberInput.validate]). [mustBeBelow] / [mustBeAbove] come from another value, [reserved] values are refused.
     * The sign key is offered only when [min] is negative.
     */
    @JvmStatic
    @JvmOverloads
    fun inputNumber(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        hint: CharSequence?,
        prefill: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        min: Int,
        max: Int,
        onResult: IntConsumer,
        mustBeBelow: Int? = null,
        mustBeAbove: Int? = null,
        reserved: Set<Int> = emptySet(),
        onCancel: Runnable? = null,
    ): AlertDialog {
        val built = buildInputNumber(context, title, message, hint, prefill, positive, negative, min, max, onResult, mustBeBelow, mustBeAbove, reserved, onCancel)
        return safeShow(built.dialog, context, built.onShow)
    }

    /** The unshown dialog of [inputNumber]. */
    fun buildInputNumber(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        hint: CharSequence?,
        prefill: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        min: Int,
        max: Int,
        onResult: IntConsumer,
        mustBeBelow: Int? = null,
        mustBeAbove: Int? = null,
        reserved: Set<Int> = emptySet(),
        onCancel: Runnable? = null,
    ): Built {
        val range = min..max
        fun check(text: CharSequence?) = NumberInput.validate(text, range, mustBeBelow, mustBeAbove, reserved)
        var inputType = InputType.TYPE_CLASS_NUMBER
        if (min < 0) inputType = inputType or InputType.TYPE_NUMBER_FLAG_SIGNED
        return buildInput(
            context, title, message, hint, prefill, positive, negative,
            { text -> (check(text) as? NumberInput.Result.Ok)?.let { onResult.accept(it.value) } },
            { text -> check(text) is NumberInput.Result.Ok },
            inputType, false, onCancel,
            { ctx, text ->
                // nothing is said about an empty text or a sign still being typed; the button stays disabled
                val r = check(text)
                if (r is NumberInput.Result.Error && text.isNotBlank() && text.trim() != "-") numberErrorText(ctx, r.reason, range, mustBeBelow, mustBeAbove) else null
            },
            // the allowed range is said up front; an inline error replaces it while the text is refused
            context.getString(R.string.number_input_helper_range, min, max),
        )
    }

    private fun numberErrorText(ctx: Context, reason: NumberInput.Reason, range: IntRange, below: Int?, above: Int?): String = when (reason) {
        NumberInput.Reason.INVALID -> ctx.getString(R.string.number_input_error_invalid)
        NumberInput.Reason.TOO_LOW -> ctx.getString(R.string.number_input_error_min, range.first)
        NumberInput.Reason.TOO_HIGH -> ctx.getString(R.string.number_input_error_max, range.last)
        NumberInput.Reason.NOT_BELOW -> ctx.getString(R.string.number_input_error_below, below ?: 0)
        NumberInput.Reason.NOT_ABOVE -> ctx.getString(R.string.number_input_error_above, above ?: 0)
        NumberInput.Reason.RESERVED -> ctx.getString(R.string.number_input_error_reserved)
    }

    private fun buildInput(
        context: Context,
        title: CharSequence?,
        message: CharSequence?,
        hint: CharSequence?,
        prefill: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        onResult: Consumer<String>,
        validator: Predicate<CharSequence>?,
        inputType: Int,
        password: Boolean,
        onCancel: Runnable?,
        errorFor: ((Context, CharSequence) -> String?)?,
        helper: CharSequence? = null,
    ): Built {
        val builder = MaterialAlertDialogBuilder(context).setTitle(title)
        val view = LayoutInflater.from(builder.context).inflate(R.layout.dialog_input, null)
        if (message != null) {
            view.findViewById<TextView>(R.id.dialog_input_message).apply {
                text = message
                visibility = View.VISIBLE
            }
        }
        val layout = view.findViewById<TextInputLayout>(R.id.dialog_input_layout)
        val edit = view.findViewById<TextInputEditText>(R.id.dialog_input_edit)
        layout.hint = hint
        layout.helperText = helper
        if (password) layout.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        edit.inputType = inputType
        if (prefill != null) {
            edit.setText(prefill)
            edit.setSelection(edit.length())
        }
        edit.imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        builder.setView(view)
            .setPositiveButton(positive) { _, _ -> onResult.accept(edit.text?.toString().orEmpty()) }
        if (negative != null) builder.setNegativeButton(negative) { _, _ -> onCancel?.run() }
        if (onCancel != null) builder.setOnCancelListener { onCancel.run() }
        val dialog = builder.create()

        fun validate() {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = validator?.test(edit.text ?: "") ?: true
            if (errorFor != null) layout.error = errorFor(builder.context, edit.text ?: "")
        }
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = validate()
        })
        edit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                if (validator?.test(edit.text ?: "") ?: true) {
                    onResult.accept(edit.text?.toString().orEmpty())
                    dialog.dismiss()
                }
                true
            } else false
        }
        // keyboard up on show, and the dialog shrinks above it instead of being covered
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        return Built(dialog) {
            edit.requestFocus()
            dialog.window?.let { w -> WindowInsetsControllerCompat(w, edit).show(WindowInsetsCompat.Type.ime()) }
            validate()
        }
    }

    /**
     * A form dialog around a custom view (typically outlined [TextInputLayout]s). [createView] gets the dialog's themed context.
     * [onSubmit] runs on the positive button and returns true when the form is valid (the dialog then closes); on false the
     * dialog stays open, so [onSubmit] shows its errors inline with [TextInputLayout.setError]. [onShown] runs once the dialog is shown.
     */
    fun form(
        context: Context,
        title: CharSequence?,
        positive: CharSequence,
        negative: CharSequence?,
        createView: (Context) -> View,
        onSubmit: () -> Boolean,
        onShown: (() -> Unit)? = null,
    ): AlertDialog {
        val builder = MaterialAlertDialogBuilder(context).setTitle(title)
        builder.setView(createView(builder.context))
            .setPositiveButton(positive, null)
        if (negative != null) builder.setNegativeButton(negative, null)
        val dialog = builder.create()
        // the dialog shrinks above the keyboard instead of being covered
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        return safeShow(dialog, context) {
            // replaces the default click handler, which would always dismiss
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                if (onSubmit()) dialog.dismiss()
            }
            onShown?.invoke()
        }
    }

    /** Clears [layout]'s inline error as soon as the user edits [edit]. */
    internal fun clearErrorOnEdit(layout: TextInputLayout, edit: TextInputEditText) {
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                layout.error = null
            }
        })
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
        val dialog = safeShow(builder.setView(view).create(), context)
        return ProgressHandle(dialog, text, activityOf(context))
    }
}
