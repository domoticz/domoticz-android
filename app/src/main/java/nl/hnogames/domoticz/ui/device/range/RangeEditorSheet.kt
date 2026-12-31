package nl.hnogames.domoticz.ui.device.range

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticz.ui.message.UndoBar
import android.app.Application
import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.device.detail.SheetShow
import nl.hnogames.domoticz.ui.sheet.AppBottomSheet
import nl.hnogames.domoticz.utils.ServerErrors

/**
 * Bottom sheet that edits the colour ranges (the `Color` field) of a sensor or thermostat: a live preview bar and one row
 * per range. Only the idx is kept in the arguments; the device is asked from the page ([RangeEditorHost]) the first time,
 * and the rows then live in the [RangeEditorViewModel], so a rotation keeps them. While the rows are changed the sheet
 * cannot be dragged away and Back asks before it discards them.
 */
class RangeEditorSheet : AppBottomSheet() {
    private lateinit var model: RangeEditorViewModel
    private var behavior: BottomSheetBehavior<*>? = null
    private var back: OnBackPressedCallback? = null
    private var finished = false
    private var wasBusy = false

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    private fun host(): RangeEditorHost? = parentFragment as? RangeEditorHost

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        // the fields and the buttons stay above the keyboard
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        behavior = (dialog as? BottomSheetDialog)?.behavior
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_range_editor, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireContext().applicationContext as Application
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AndroidRangeWriter(app).let { RangeEditorViewModel(it, it) as T }
        })[RangeEditorViewModel::class.java]
        if (!model.started && !start()) {
            dismissAllowingStateLoss()
            return
        }

        view.findViewById<TextView>(R.id.range_device).text = model.title
        view.findViewById<View>(R.id.range_add).setOnClickListener { model.add() }
        view.findViewById<View>(R.id.range_remove_all).setOnClickListener { askRemoveAll() }
        view.findViewById<View>(R.id.range_cancel).setOnClickListener { close() }
        view.findViewById<View>(R.id.range_save).setOnClickListener {
            dialog?.window?.let { WindowInsetsControllerCompat(it, view).hide(WindowInsetsCompat.Type.ime()) }
            model.save()
        }
        val callback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = close()
        }
        back = callback
        requireComponentDialog().onBackPressedDispatcher.addCallback(viewLifecycleOwner, callback)

        model.onChange = { render(view) }
        render(view)
        // after a rotation the offer to put a row back is made again
        view.post { offerUndo() }
    }

    private fun offerUndo() {
        val sheet = view ?: return
        if (model.busy) return
        val removed = model.undo.peek() as? RangeEditorViewModel.Removed ?: return
        UndoBar.show(sheet, getString(R.string.range_editor_row_removed), model.undo, sheet.findViewById(R.id.range_save)) {
            model.restore(removed)
        }
    }

    /** Reads the device from the page into the ViewModel; false when the page has no such device or it takes no ranges. */
    private fun start(): Boolean {
        val idx = requireArguments().getInt(ARG_IDX)
        val device = host()?.rangeDevice(idx) ?: return false
        val ui = DeviceUiMapper(MapperConfig(), AndroidLabelSource).fromDevice(device)
        val format = ui.rangeFormat ?: return false
        val json = DeviceJson.parse(device.jsonObject)
        val key = (format as? RangeFormat.Keyed)?.key
        model.start(
            idx, ui.name, format,
            RangeBars.parse(json.opt("Color"), key),
            RangeBars.valueFor(json, format is RangeFormat.Flat, key)
        )
        return true
    }

    /** Cancel and Back: asks first when there are changes; nothing while the save runs. */
    private fun close() {
        if (model.busy) return
        if (!model.dirty) {
            dismissAllowingStateLoss()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.range_editor_discard_title)
            .setMessage(R.string.range_editor_discard_message)
            .setPositiveButton(R.string.range_editor_discard) { _, _ -> dismissAllowingStateLoss() }
            .setNegativeButton(R.string.range_editor_keep, null)
            .show()
    }

    private fun askRemoveAll() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.range_editor_remove_all_title)
            .setMessage(R.string.range_editor_remove_all_message)
            .setPositiveButton(R.string.range_editor_remove_all) { _, _ -> model.clear() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun render(view: View) {
        if (model.saved) {
            finishSaved()
            return
        }
        val rows = model.rows
        val validation = model.validation()
        val errors = (validation as? RangeValidation.Invalid)?.rowErrors.orEmpty()

        // preview: the rows that are complete enough, with the value of the device
        val preview = view.findViewById<View>(R.id.range_preview)
        val drawable = RangeValidator.drawable(rows)
        val description = RangeBarLabels.show(
            RangeBar(drawable, model.value),
            view.findViewById(R.id.range_bar), view.findViewById(R.id.range_start), view.findViewById(R.id.range_end)
        )
        preview.visibility = if (description == null) View.GONE else View.VISIBLE
        preview.contentDescription = description

        view.findViewById<View>(R.id.range_empty).visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.range_remove_all).visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE

        syncRows(view.findViewById(R.id.range_rows), rows, errors)

        val message = view.findViewById<TextView>(R.id.range_message)
        val text = model.error?.let { errorText(it) }
            ?: if ((validation as? RangeValidation.Invalid)?.mixedDirection == true) getString(R.string.range_editor_error_direction) else null
        message.text = text.orEmpty()
        message.visibility = if (text == null) View.GONE else View.VISIBLE

        val busy = model.busy
        // an Undo which was held during the save is offered again
        if (wasBusy && !busy) view.post { offerUndo() }
        wasBusy = busy
        view.findViewById<LinearProgressIndicator>(R.id.range_progress).visibility = if (busy) View.VISIBLE else View.INVISIBLE
        view.findViewById<MaterialButton>(R.id.range_save).isEnabled = model.canSave
        view.findViewById<View>(R.id.range_cancel).isEnabled = !busy
        view.findViewById<View>(R.id.range_add).isEnabled = !busy
        view.findViewById<View>(R.id.range_remove_all).isEnabled = !busy

        // changes keep the sheet: no drag away, no tap on the scrim, Back asks
        val keep = model.dirty || busy
        behavior?.isDraggable = !keep
        dialog?.setCanceledOnTouchOutside(!keep)
        back?.isEnabled = keep
    }

    private fun errorText(e: SaveError): String = when (e) {
        SaveError.CantEdit -> getString(R.string.range_editor_cant_edit)
        SaveError.NotAdmin -> getString(R.string.range_editor_forbidden)
        is SaveError.Other -> ServerErrors.message(context, e.error, getString(R.string.range_editor_failed)).orEmpty()
    }

    /** The server took the ranges: close, tell on the page, and refresh the device there. Once. */
    private fun finishSaved() {
        if (finished) return
        finished = true
        val anchor = parentFragment?.view ?: requireActivity().findViewById(android.R.id.content)
        val sync = host()?.rangeSync()
        val idx = model.idx
        model.onChange = null
        val saved = AppMessage(getString(R.string.range_editor_saved), MessageKind.SUCCESS)
        val context = requireContext()
        dismissAllowingStateLoss()
        AppMessages.show(context, saved, anchor)
        sync?.refreshDevice(idx)
    }

    /** Builds the row views when the count changed, else only updates colours, errors and enabled state in place (the fields keep focus). */
    private fun syncRows(container: ViewGroup, rows: List<RangeRow>, errors: Map<Int, Set<RangeError>>) {
        if (container.childCount != rows.size) {
            container.removeAllViews()
            rows.forEachIndexed { i, row -> container.addView(buildRow(container, i, row)) }
        }
        val busy = model.busy
        val outline = MaterialColors.getColor(container, com.google.android.material.R.attr.colorOutline)
        rows.forEachIndexed { i, row ->
            val v = container.getChildAt(i)
            val e = errors[i].orEmpty()
            val swatch = v.findViewById<MaterialCardView>(R.id.range_row_swatch)
            swatch.setCardBackgroundColor(row.argb)
            swatch.strokeColor = outline
            swatch.contentDescription = getString(R.string.range_editor_row_swatch, i + 1, RangeColorPicker.hex(row.argb))
            swatch.isEnabled = !busy
            v.findViewById<View>(R.id.range_row_delete).isEnabled = !busy
            v.findViewById<View>(R.id.range_row_from).isEnabled = !busy
            v.findViewById<View>(R.id.range_row_to).isEnabled = !busy
            v.findViewById<TextInputLayout>(R.id.range_row_from_layout).error =
                if (RangeError.FROM_INVALID in e) getString(R.string.range_editor_error_number) else null
            v.findViewById<TextInputLayout>(R.id.range_row_to_layout).error = when {
                RangeError.TO_INVALID in e -> getString(R.string.range_editor_error_number)
                RangeError.FROM_EQUALS_TO in e -> getString(R.string.range_editor_error_equal)
                else -> null
            }
        }
    }

    private fun buildRow(container: ViewGroup, index: Int, row: RangeRow): View {
        val v = LayoutInflater.from(container.context).inflate(R.layout.item_range_row, container, false)
        // the rows share their view ids: the saved view state of one must not be restored into another (the ViewModel has the rows)
        v.isSaveFromParentEnabled = false
        val from = v.findViewById<TextInputEditText>(R.id.range_row_from)
        val to = v.findViewById<TextInputEditText>(R.id.range_row_to)
        from.setText(row.fromText)
        to.setText(row.toText)
        from.doAfterTextChanged { t -> model.rows.getOrNull(index)?.let { model.update(index, it.copy(fromText = t?.toString().orEmpty())) } }
        to.doAfterTextChanged { t -> model.rows.getOrNull(index)?.let { model.update(index, it.copy(toText = t?.toString().orEmpty())) } }
        v.findViewById<View>(R.id.range_row_delete).apply {
            contentDescription = getString(R.string.range_editor_row_delete, index + 1)
            setOnClickListener {
                model.remove(index)
                offerUndo()
            }
        }
        v.findViewById<View>(R.id.range_row_swatch).setOnClickListener {
            val current = model.rows.getOrNull(index) ?: return@setOnClickListener
            RangeColorPicker.show(requireContext(), current.argb) { argb ->
                model.rows.getOrNull(index)?.let { model.update(index, it.copy(argb = argb)) }
            }
        }
        return v
    }

    override fun onDestroyView() {
        if (::model.isInitialized) model.onChange = null
        behavior = null
        back = null
        super.onDestroyView()
        // the page view can go while the page fragment lives on; a sheet without its page must not stay (a rotation keeps it)
        if (activity?.isChangingConfigurations != true) dismissAllowingStateLoss()
    }

    companion object {
        const val TAG = "RangeEditorSheet"
        private const val ARG_IDX = "idx"

        fun newInstance(idx: Int): RangeEditorSheet = RangeEditorSheet().apply {
            arguments = Bundle().apply { putInt(ARG_IDX, idx) }
        }

        /** Opens the editor of device [idx] on [page], which must be a [RangeEditorHost]. Does nothing while one is open. */
        @JvmStatic
        fun show(page: Fragment, idx: Int) {
            if (page !is RangeEditorHost || !page.isAdded) return
            val fm = page.childFragmentManager
            if (fm.isStateSaved || fm.isDestroyed) return
            SheetShow.show(fm, newInstance(idx), TAG)
        }
    }
}
