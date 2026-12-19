package nl.hnogames.domoticz.ui.dialog

import android.app.Dialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import androidx.fragment.app.viewModels
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R

/**
 * Multi-select device picker (see [DevicePickerDialog.showMulti]): searchable list with a checkbox per device. The list is loaded when the
 * dialog opens ([DevicePickerMultiViewModel]); while it loads there is a progress indicator, when it fails an offline message with Retry.
 * OK is enabled only for a loaded list, so a failed load can never save anything. Never asks for or stores a device password.
 * Rotation brings back the dialog with the same list, selection and search text.
 */
class DevicePickerMultiFragment : AppCompatDialogFragment() {
    private val model: DevicePickerMultiViewModel by viewModels()
    private var query: String = ""

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val tag = args.getString(ARG_TAG).orEmpty()
        model.start(args.getStringArray(ARG_SELECTED)?.toList().orEmpty())
        query = savedInstanceState?.getString(STATE_QUERY) ?: query

        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(args.getString(ARG_TITLE) ?: getString(R.string.device_picker_title))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.ok) { _, _ ->
                model.state.value?.result()?.let {
                    parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(RESULT_TAG to tag, RESULT_IDXS to it.toTypedArray()))
                }
            }
        val ctx = builder.context
        val density = ctx.resources.displayMetrics.density
        val pad = (24 * density).toInt()
        val subtle = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)

        val inputLayout = TextInputLayout(ctx).apply {
            hint = ctx.getString(R.string.search_items)
            setPadding(pad, 0, pad, 0)
        }
        val input = TextInputEditText(inputLayout.context).apply {
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setText(query)
        }
        inputLayout.addView(input)

        val adapter = DevicePickerRowAdapter(ctx, checkable = true) { row -> model.state.value?.isChecked(row.idx) == true }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val list = ListView(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(match, match)
            this.adapter = adapter
            setOnItemClickListener { _, _, position, _ -> adapter.shown.getOrNull(position)?.let { model.toggle(it.idx) } }
        }
        val empty = TextView(ctx).apply {
            gravity = Gravity.CENTER
            setTextColor(subtle)
            layoutParams = FrameLayout.LayoutParams(match, match)
        }
        val progress = CircularProgressIndicator(ctx).apply {
            isIndeterminate = true
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }
        val offlineText = TextView(ctx).apply {
            gravity = Gravity.CENTER
            setTextColor(subtle)
            setText(R.string.device_picker_offline)
        }
        val retry = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setText(R.string.retry)
            setOnClickListener { model.retry() }
        }
        val offline = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, 0, pad, 0)
            layoutParams = FrameLayout.LayoutParams(match, match)
            addView(offlineText)
            addView(retry, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (12 * density).toInt()
            })
        }
        val maxListHeight = (300 * density).toInt()
        // 300dp tall, but shrinks to whatever room is left (small/landscape screens, keyboard open)
        val frame = object : FrameLayout(ctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val avail = MeasureSpec.getSize(heightMeasureSpec)
                val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maxListHeight else minOf(maxListHeight, avail)
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
            }
        }.apply {
            addView(list)
            addView(empty)
            addView(progress)
            addView(offline)
        }
        builder.setView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(inputLayout)
            addView(frame)
        })
        val dialog = builder.create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        fun render() {
            val state = model.state.value ?: return
            val loaded = state as? DevicePickerMultiState.Loaded
            val shown = if (loaded != null) DevicePickerFilter.filter(loaded.rows, query) else emptyList()
            inputLayout.visibility = if (loaded != null && loaded.rows.isNotEmpty()) View.VISIBLE else View.GONE
            progress.visibility = if (state is DevicePickerMultiState.Loading) View.VISIBLE else View.GONE
            offline.visibility = if (state is DevicePickerMultiState.Offline) View.VISIBLE else View.GONE
            list.visibility = if (loaded != null) View.VISIBLE else View.GONE
            empty.visibility = if (loaded != null && shown.isEmpty()) View.VISIBLE else View.GONE
            empty.setText(if (loaded?.rows.isNullOrEmpty()) R.string.dialog_list_empty else R.string.device_picker_no_results)
            adapter.shown = shown
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = state.canConfirm
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                render()
            }
        })
        input.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                dialog.window?.let { WindowInsetsControllerCompat(it, v).hide(WindowInsetsCompat.Type.ime()) }
                true
            } else false
        }
        dialog.setOnShowListener { render() }
        model.state.observe(this) { render() }
        return dialog
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_QUERY, query)
    }

    companion object {
        const val REQUEST_KEY = "device_picker_multi_result"
        const val RESULT_TAG = "tag"
        const val RESULT_IDXS = "idxs"
        private const val ARG_TAG = "tag"
        private const val ARG_TITLE = "title"
        internal const val ARG_SELECTED = "selected"
        private const val STATE_QUERY = "query"

        fun show(fm: FragmentManager, tag: String, title: String?, selected: Set<String>): Boolean {
            if (fm.findFragmentByTag(tag) != null) return true
            if (fm.isStateSaved) return false
            DevicePickerMultiFragment().apply {
                arguments = bundleOf(ARG_TAG to tag, ARG_TITLE to title, ARG_SELECTED to selected.toTypedArray())
            }.show(fm, tag)
            return true
        }

        fun listen(fm: FragmentManager, owner: LifecycleOwner, onResult: (String, Set<String>) -> Unit) {
            fm.setFragmentResultListener(REQUEST_KEY, owner) { _, b ->
                onResult(b.getString(RESULT_TAG).orEmpty(), b.getStringArray(RESULT_IDXS)?.toSet().orEmpty())
            }
        }
    }
}
