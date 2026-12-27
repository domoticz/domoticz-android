package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import android.app.Dialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.dialog.DevicePickerFilter
import nl.hnogames.domoticz.ui.dialog.DevicePickerRow

/**
 * The multi-choice dialog (Material 3) in which the user picks the devices to compare, with a search field when the list is long.
 * A dialog fragment, so a rotation brings it back with its choices and never a second one: it keeps everything in its arguments and
 * saved state, and reports through the fragment result [REQUEST_KEY] (see [listen]) with [RESULT_CONFIRMED] and [RESULT_IDXS]. The
 * choices follow [CompareSelection]: the anchor device stays first and chosen, a 9th device is refused with a note.
 */
class CompareDevicePicker : AppCompatDialogFragment() {
    private var checked: List<Int> = emptyList()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val idxs = args.getIntArray(ARG_IDXS) ?: IntArray(0)
        val names = args.getStringArray(ARG_NAMES) ?: emptyArray()
        val anchor = args.getInt(ARG_ANCHOR, 0).takeIf { it > 0 }
        checked = CompareSelection.normalize(
            savedInstanceState?.getIntArray(STATE_CHECKED)?.toList() ?: args.getIntArray(ARG_SELECTED)?.toList().orEmpty(), anchor
        )
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.compare_pick_title)
            .setPositiveButton(R.string.ok) { _, _ -> send(true) }
            .setNegativeButton(R.string.cancel) { _, _ -> send(false) }
        val ctx = builder.context
        if (idxs.isEmpty() || idxs.size != names.size) {
            builder.setMessage(R.string.dialog_list_empty)
            return builder.create()
        }
        val pad = ctx.resources.getDimensionPixelSize(R.dimen.compare_picker_padding)
        val all = idxs.indices.map { DevicePickerRow(idxs[it], names[it], "", it) }
        var shown: List<DevicePickerRow> = all

        val inputLayout = TextInputLayout(ctx).apply {
            hint = ctx.getString(R.string.search_items)
            setPadding(pad, 0, pad, 0)
            visibility = if (all.size >= SEARCH_FROM) View.VISIBLE else View.GONE
        }
        val input = TextInputEditText(inputLayout.context).apply { setSingleLine() }
        inputLayout.addView(input)

        val list = ListView(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val empty = TextView(ctx).apply {
            gravity = Gravity.CENTER
            setText(R.string.device_picker_no_results)
            setTextColor(MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val maxListHeight = ctx.resources.getDimensionPixelSize(R.dimen.compare_picker_list_max_height)
        // as tall as the rows need, at most [R.dimen.compare_picker_list_max_height], and less where there is no more room (landscape, keyboard open)
        val frame = object : FrameLayout(ctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val avail = MeasureSpec.getSize(heightMeasureSpec)
                val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maxListHeight else minOf(maxListHeight, avail)
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST))
            }
        }.apply {
            addView(list)
            addView(empty)
        }
        list.emptyView = empty

        // the rows show the selection themselves (not the list's choice mode), so a search that changes the rows keeps the checks right
        val adapter = object : ArrayAdapter<String>(ctx, R.layout.item_compare_picker_row, ArrayList()) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = super.getView(position, convertView, parent) as CheckedTextView
                val idx = shown.getOrNull(position)?.idx
                row.isChecked = idx != null && idx in checked
                return row
            }
        }
        list.adapter = adapter
        fun refresh() {
            shown = DevicePickerFilter.filter(all, input.text?.toString().orEmpty())
            adapter.clear()
            adapter.addAll(shown.map { it.name })
            adapter.notifyDataSetChanged()
        }
        refresh()
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })
        list.setOnItemClickListener { _, _, position, _ ->
            val idx = shown.getOrNull(position)?.idx ?: return@setOnItemClickListener
            val result = CompareSelection.toggle(checked, idx, anchor)
            checked = result.selection
            adapter.notifyDataSetChanged() // the selection decides what is checked (a refused 9th device, the anchor)
            if (result.refused) AppMessages.show(ctx, AppMessage(ctx.getString(R.string.compare_limit, PaletteSlots.MAX_COMPARE)))
        }

        builder.setView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(inputLayout)
            addView(frame)
        })
        return builder.create().also { it.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putIntArray(STATE_CHECKED, checked.toIntArray())
    }

    /** Back and a tap outside close the picker without a choice. */
    override fun onCancel(dialog: android.content.DialogInterface) {
        super.onCancel(dialog)
        send(false)
    }

    private fun send(confirmed: Boolean) {
        parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(RESULT_CONFIRMED to confirmed, RESULT_IDXS to checked.toIntArray()))
    }

    companion object {
        const val TAG = "compare_device_picker"
        const val REQUEST_KEY = "compare_device_picker_result"
        const val RESULT_CONFIRMED = "confirmed"
        const val RESULT_IDXS = "idxs"
        private const val ARG_IDXS = "idxs"
        private const val ARG_NAMES = "names"
        private const val ARG_SELECTED = "selected"
        private const val ARG_ANCHOR = "anchor"
        private const val STATE_CHECKED = "checked"

        /** The list gets a search field from this many devices. */
        const val SEARCH_FROM = 8

        /** Shows the picker of [candidates] with [selected] chosen in [fm]; [anchor] (0 for none) stays chosen and first. Returns false when it could not be shown now (the state is saved); true when it is shown or one is open already. */
        @JvmStatic
        fun show(fm: FragmentManager, candidates: List<CompareCandidate>, selected: List<Int>, anchor: Int): Boolean {
            if (fm.findFragmentByTag(TAG) != null) return true
            if (fm.isStateSaved) return false
            CompareDevicePicker().apply {
                arguments = bundleOf(
                    ARG_IDXS to candidates.map { it.idx }.toIntArray(),
                    ARG_NAMES to candidates.map { it.name }.toTypedArray(),
                    ARG_SELECTED to selected.toIntArray(),
                    ARG_ANCHOR to anchor
                )
            }.show(fm, TAG)
            return true
        }

        /** [onResult] (confirmed, idxs) for every result of a picker shown in [fm]; also one that was given while [owner] was away, after a rotation. */
        @JvmStatic
        fun listen(fm: FragmentManager, owner: LifecycleOwner, onResult: (Boolean, IntArray) -> Unit) {
            fm.setFragmentResultListener(REQUEST_KEY, owner) { _, b ->
                onResult(b.getBoolean(RESULT_CONFIRMED), b.getIntArray(RESULT_IDXS) ?: IntArray(0))
            }
        }
    }
}
