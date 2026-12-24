package nl.hnogames.domoticz.ui.triggers.routine

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.triggers.TriggerTexts

/**
 * The stored triggers that can be added to the routine; the others say why not. Shown by the editor in its child
 * fragment manager, whose view model it uses.
 */
class RoutineSourceSheet : BottomSheetDialogFragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_routine_source, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val model = ViewModelProvider(requireParentFragment())[RoutineEditorViewModel::class.java]
        view.findViewById<View>(R.id.source_new).setOnClickListener {
            (parentFragment as? RoutineEditorFragment)?.newTrigger()
            dismiss()
        }
        model.changes.observe(viewLifecycleOwner) { render(view, model.editor) }
    }

    private fun render(view: View, editor: RoutineEditorController) {
        val choices = editor.sourceChoices()
        view.findViewById<View>(R.id.source_empty).visibility = if (choices.isEmpty()) View.VISIBLE else View.GONE
        val rows = view.findViewById<LinearLayout>(R.id.source_rows)
        rows.removeAllViews()
        val inflater = LayoutInflater.from(view.context)
        for (choice in choices) {
            val row = inflater.inflate(R.layout.item_routine_editor_row, rows, false)
            row.findViewById<TextView>(R.id.row_title).text = choice.name
            row.findViewById<TextView>(R.id.row_sub).text = listOfNotNull(
                TriggerTexts.kindName(view.context, choice.kind),
                choice.alsoUsedBy.takeIf { it.isNotEmpty() }
                    ?.let { getString(R.string.routine_also_used_by, it.joinToString(", ")) },
            ).joinToString("\n")
            val note = row.findViewById<TextView>(R.id.row_note)
            val why = when {
                choice.checking -> getString(R.string.routine_reading_device)
                choice.phraseUsedBy != null -> getString(R.string.routine_phrase_used_by, choice.phraseUsedBy)
                else -> choice.refusal?.let { RoutineEditorStrings.source(view.context, it) }
            }
            note.text = why
            note.visibility = if (why == null) View.GONE else View.VISIBLE
            row.findViewById<View>(R.id.row_error).visibility = View.GONE
            row.findViewById<View>(R.id.row_more).visibility = View.GONE
            val body = row.findViewById<View>(R.id.row_text)
            if (why == null) {
                body.setOnClickListener {
                    editor.addSource(choice.kind, choice.source)
                    dismiss()
                }
            } else {
                body.isClickable = false
                body.background = null
            }
            rows.addView(row)
        }
    }

    companion object {
        const val TAG = "routine_source"
    }
}
