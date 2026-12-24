package nl.hnogames.domoticz.ui.triggers.routine

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.slider.Slider
import com.skydoves.colorpickerview.ColorPickerView
import com.skydoves.colorpickerview.listeners.ColorListener
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.routine.RoutineColor
import nl.hnogames.domoticz.ui.device.color.ColorChipRow
import nl.hnogames.domoticz.ui.device.color.ColorLightMode
import nl.hnogames.domoticz.ui.device.color.ColorPresets
import nl.hnogames.domoticz.ui.device.color.ColorValue
import nl.hnogames.domoticz.ui.device.color.RecentColorStore
import nl.hnogames.domoticz.ui.device.color.keepTouches
import nl.hnogames.domoticz.ui.device.color.setUpKelvinTrack
import nl.hnogames.domoticz.ui.device.color.showColorHeader

/**
 * Picks the colour of a routine action on the layout of the colour sheet. Nothing is sent to the lamp: the choice goes
 * back as a fragment result.
 */
class RoutineColorSheet : BottomSheetDialogFragment() {
    private var chosen: ColorValue? = null
    private var brightness = DEFAULT_BRIGHTNESS
    private var whiteTab = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        BottomSheetDialog(requireContext(), R.style.AppTheme_BottomSheetDialog)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_color_light, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val args = requireArguments()
        val mode = ColorLightMode.valueOf(args.getString(ARG_MODE)!!)
        val state = savedInstanceState ?: args
        chosen = RoutineColor.decode(state.getString(ARG_COLOR))?.takeIf { RoutineColor.supports(mode, it) }
        brightness = state.getInt(ARG_BRIGHTNESS, DEFAULT_BRIGHTNESS)
        whiteTab = savedInstanceState?.getBoolean(STATE_WHITE) ?: (chosen is ColorValue.Kelvin)

        view.findViewById<TextView>(R.id.color_title).text = args.getString(ARG_TITLE)
        // night and full light are commands to the lamp
        (view.findViewById<View>(R.id.color_night).parent as View).isVisible = false
        val action = view.findViewById<MaterialButton>(R.id.color_action)
        val picker = view.findViewById<ColorPickerView>(R.id.color_picker)
        val kelvin = view.findViewById<Slider>(R.id.color_kelvin)
        val kelvinWrapper = view.findViewById<View>(R.id.color_kelvin_wrapper)
        val chips = ColorChipRow(view.findViewById(R.id.color_chips))
        val recents = RecentColorStore.of(requireContext(), args.getString(ARG_SERVER).orEmpty()).list()

        fun showChosen() {
            showColorHeader(view, chosen) { it }
            action.isEnabled = chosen != null
        }

        fun showValue(value: ColorValue) {
            // moved by code: the listeners ignore it (fromUser is false)
            when (value) {
                is ColorValue.Rgb -> picker.post { runCatching { picker.selectByHsvColor(value.argb) } }
                is ColorValue.Kelvin -> kelvin.value = value.value.toFloat()
            }
        }

        fun showChips() {
            val chipMode = when {
                mode != ColorLightMode.RGBWW -> mode
                whiteTab -> ColorLightMode.WW
                else -> ColorLightMode.RGB
            }
            chips.bind(ColorPresets.chips(recents, chipMode), chosen) { value ->
                chosen = value
                showValue(value)
                showChosen()
                showChips()
            }
        }

        fun showTab() {
            picker.isVisible = mode.hasPalette && (mode != ColorLightMode.RGBWW || !whiteTab)
            kelvinWrapper.isVisible = mode.hasKelvin && (mode != ColorLightMode.RGBWW || whiteTab)
            showChips()
        }

        picker.setColorListener(ColorListener { color, fromUser ->
            if (fromUser) {
                chosen = ColorValue.Rgb(color)
                showChosen()
            }
        })
        keepTouches(picker, ::behavior) { showChips() }
        setUpKelvinTrack(view, kelvin)
        kelvin.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                chosen = ColorValue.Kelvin(value.toInt())
                showChosen()
            }
        }
        keepTouches(kelvin, ::behavior)

        if (mode == ColorLightMode.RGBWW) {
            val toggle = view.findViewById<MaterialButtonToggleGroup>(R.id.color_mode)
            toggle.isVisible = true
            toggle.check(if (whiteTab) R.id.color_mode_white else R.id.color_mode_colour)
            toggle.addOnButtonCheckedListener { _, id, checked ->
                if (!checked) return@addOnButtonCheckedListener
                whiteTab = id == R.id.color_mode_white
                showTab()
            }
        }

        val level = view.findViewById<Slider>(R.id.color_brightness)
        level.setLabelFormatter { value -> getString(R.string.detail_level_value, value.toInt()) }
        level.value = brightness.toFloat()
        level.addOnChangeListener { _, value, _ -> brightness = value.toInt() }
        keepTouches(level, ::behavior)

        view.findViewById<MaterialButton>(R.id.color_cancel).apply {
            isVisible = true
            setOnClickListener { dismissAllowingStateLoss() }
        }
        action.setText(R.string.color_apply)
        action.setOnClickListener {
            val value = chosen ?: return@setOnClickListener
            parentFragmentManager.setFragmentResult(
                REQUEST_KEY,
                bundleOf(
                    RESULT_KEY to args.getInt(ARG_KEY),
                    RESULT_COLOR to RoutineColor.encode(value),
                    RESULT_BRIGHTNESS to brightness,
                ),
            )
            dismissAllowingStateLoss()
        }

        showTab()
        showChosen()
        chosen?.let { showValue(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(ARG_COLOR, chosen?.let { RoutineColor.encode(it) })
        outState.putInt(ARG_BRIGHTNESS, brightness)
        outState.putBoolean(STATE_WHITE, whiteTab)
    }

    private fun behavior() = (dialog as? BottomSheetDialog)?.behavior

    companion object {
        const val TAG = "RoutineColorSheet"
        const val REQUEST_KEY = "routine_color"
        const val RESULT_KEY = "key"
        const val RESULT_COLOR = "color"
        const val RESULT_BRIGHTNESS = "brightness"
        private const val ARG_KEY = "key"
        private const val ARG_TITLE = "title"
        private const val ARG_MODE = "mode"
        private const val ARG_SERVER = "server"
        private const val ARG_COLOR = "color"
        private const val ARG_BRIGHTNESS = "brightness"
        private const val STATE_WHITE = "white"
        private const val DEFAULT_BRIGHTNESS = 100

        /** [color] and [value] are what the action holds; anything unreadable starts with no colour and full brightness. */
        fun show(
            fm: FragmentManager, key: Int, title: String, mode: ColorLightMode, serverId: String,
            color: String?, value: Double?,
        ) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            RoutineColorSheet().apply {
                arguments = bundleOf(
                    ARG_KEY to key, ARG_TITLE to title, ARG_MODE to mode.name, ARG_SERVER to serverId,
                    ARG_COLOR to color, ARG_BRIGHTNESS to (RoutineColor.brightness(value) ?: DEFAULT_BRIGHTNESS),
                )
            }.show(fm, TAG)
        }
    }
}
