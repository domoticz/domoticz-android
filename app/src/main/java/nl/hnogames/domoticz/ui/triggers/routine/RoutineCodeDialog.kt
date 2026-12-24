package nl.hnogames.domoticz.ui.triggers.routine

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R

/**
 * Asks the code of an action. Unlike the other text dialogs it keeps the text out of the saved state and of fragment
 * results: it goes straight to the editor, which holds it in memory only.
 */
class RoutineCodeDialog : AppCompatDialogFragment() {
    private val editor get() = ViewModelProvider(requireParentFragment())[RoutineEditorViewModel::class.java].editor

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val key = args.getInt(KEY)
        val context = requireContext()
        val layout = TextInputLayout(context).apply { hint = getString(R.string.routine_code_hint) }
        val input = TextInputEditText(layout.context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            isSaveEnabled = false
            setText(editor.codeTyping)
            doAfterTextChanged { editor.codeTyping = it?.toString().orEmpty() }
        }
        layout.addView(input)
        val margin = (24 * resources.displayMetrics.density).toInt()
        val frame = FrameLayout(context).apply {
            setPadding(margin, margin / 3, margin, 0)
            addView(layout)
        }
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(getString(R.string.routine_code_title, args.getString(NAME)))
            .setView(frame)
            .setPositiveButton(android.R.string.ok) { _, _ -> editor.setCode(key, input.text?.toString()) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> editor.codeTyping = "" }
        if (args.getBoolean(STORED)) {
            builder.setNeutralButton(R.string.routine_code_remove) { _, _ -> editor.setCode(key, null) }
        }
        return builder.create().also { it.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    override fun onCancel(dialog: DialogInterface) {
        editor.codeTyping = ""
        super.onCancel(dialog)
    }

    companion object {
        private const val TAG = "routine_code"
        private const val KEY = "key"
        private const val NAME = "name"
        private const val STORED = "stored"

        fun show(fm: FragmentManager, key: Int, name: String, stored: Boolean) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            RoutineCodeDialog().apply { arguments = bundleOf(KEY to key, NAME to name, STORED to stored) }.show(fm, TAG)
        }
    }
}
