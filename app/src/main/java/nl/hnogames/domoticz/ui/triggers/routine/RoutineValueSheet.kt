package nl.hnogames.domoticz.ui.triggers.routine

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.ui.device.detail.SetpointMath

/** Picks a dim level or a temperature on a slider; answers with a fragment result under [REQUEST_KEY]. */
class RoutineValueSheet : BottomSheetDialogFragment() {
    private var index = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_routine_value, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val args = requireArguments()
        val spec = SetpointMath.spec(args.getDouble(ARG_MIN), args.getDouble(ARG_MAX), args.getDouble(ARG_STEP))
        val command = args.getString(ARG_COMMAND).orEmpty()
        val format = if (command == RoutineCommand.LEVEL.name) R.string.routine_value_percent else R.string.routine_value_degrees
        index = savedInstanceState?.getInt(STATE_INDEX) ?: spec.indexOf(args.getDouble(ARG_VALUE))
        index = index.coerceIn(0, spec.steps)
        view.findViewById<TextView>(R.id.value_title).text = args.getString(ARG_TITLE)
        val text = view.findViewById<TextView>(R.id.value_text)
        fun label(i: Int) = getString(format, spec.format(spec.valueAt(i)))
        text.text = label(index)
        val slider = view.findViewById<Slider>(R.id.value_slider)
        // a slider needs a range: with one possible value there is nothing to slide
        if (spec.steps == 0) slider.visibility = View.GONE
        else {
            slider.valueFrom = 0f
            slider.valueTo = spec.steps.toFloat()
            slider.stepSize = 1f
            slider.value = index.toFloat()
            slider.setLabelFormatter { label(it.toInt()) }
            ViewCompat.setStateDescription(slider, label(index))
            slider.addOnChangeListener { s, value, _ ->
                index = value.toInt()
                text.text = label(index)
                ViewCompat.setStateDescription(s, label(index))
            }
        }
        view.findViewById<MaterialButton>(R.id.value_ok).setOnClickListener {
            parentFragmentManager.setFragmentResult(
                REQUEST_KEY,
                bundleOf(RESULT_KEY to args.getInt(ARG_KEY), RESULT_COMMAND to command, RESULT_VALUE to spec.valueAt(index)),
            )
            dismiss()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_INDEX, index)
    }

    companion object {
        const val REQUEST_KEY = "routine_value"
        const val RESULT_KEY = "key"
        const val RESULT_COMMAND = "command"
        const val RESULT_VALUE = "value"
        private const val TAG = "routine_value_sheet"
        private const val ARG_KEY = "key"
        private const val ARG_COMMAND = "command"
        private const val ARG_TITLE = "title"
        private const val ARG_MIN = "min"
        private const val ARG_MAX = "max"
        private const val ARG_STEP = "step"
        private const val ARG_VALUE = "value"
        private const val STATE_INDEX = "index"

        fun show(
            fm: FragmentManager, key: Int, command: RoutineCommand, title: String,
            min: Double, max: Double, step: Double, value: Double,
        ) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            RoutineValueSheet().apply {
                arguments = bundleOf(
                    ARG_KEY to key, ARG_COMMAND to command.name, ARG_TITLE to title,
                    ARG_MIN to min, ARG_MAX to max, ARG_STEP to step, ARG_VALUE to value,
                )
            }.show(fm, TAG)
        }
    }
}
