package nl.hnogames.domoticz.ui.device.color

import android.annotation.SuppressLint
import android.content.DialogInterface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.slider.Slider
import com.google.android.material.snackbar.Snackbar
import com.skydoves.colorpickerview.ColorPickerView
import com.skydoves.colorpickerview.listeners.ColorListener
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticz.ui.dialog.DialogFactory
import nl.hnogames.domoticz.ui.device.detail.SheetShow
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import java.util.function.Consumer

/**
 * Bottom sheet to set the colour of a colour light: the palette for RGB, a kelvin slider (0..100) for WW, both for RGBWW,
 * and the Night and Full light buttons. Only the idx is kept in the arguments; the sheet asks its page ([ColorLightHost])
 * for the device again, so it survives a rebuild of the process, and closes when the page or the device is gone.
 */
class ColorLightSheet : BottomSheetDialogFragment() {
    private val model by lazy { ViewModelProvider(this)[ColorLightViewModel::class.java] }
    private val controller get() = model.controller

    /** The passcode prompt of Set while it is open; dismissed (not cancelled) with the view, so a rotation keeps the flag. */
    private var passcodeDialog: AlertDialog? = null

    /** Rebuilds the recent colour chips (after a value was recorded, or the tab changed); null before the view exists. */
    private var refreshChips: (() -> Unit)? = null

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    private fun host(): ColorLightHost? = parentFragment as? ColorLightHost

    private fun device(): DevicesInfo? = host()?.colorLightDevice(requireArguments().getInt(ARG_IDX))

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_color_light, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val host = host()
        val first = device()
        if (host == null || first == null) {
            dismissAllowingStateLoss()
            return
        }
        val mode = ColorLightMode.of(first.subType)
        val commands = host.colorCommands()
        val idx = first.idx
        model.start(idx, first.isProtected, ColorSendPlan.brightnessPercent(first.level, first.maxDimLevel), first.maxDimLevel)
        val controller = model.controller ?: return
        // the page is kept here, not asked again: the final value goes out while the sheet is being dismissed
        val lookup = { host.colorLightDevice(idx) }
        controller.sender = object : ColorSender {
            override fun send(value: ColorValue, final: Boolean, brightness: Int, outcome: ColorOutcome?) {
                if (final) view.findViewById<View>(R.id.color_result).isVisible = false
                lookup()?.let { commands.send(it, value, final, brightness, outcome) }
            }

            override fun level(raw: Int, outcome: ColorOutcome?) {
                lookup()?.let { commands.level(it, raw, null, outcome) }
            }

            override fun refresh() {
                host.colorSync()?.refreshDevice(idx)
            }
        }
        val action = view.findViewById<MaterialButton>(R.id.color_action)
        val cancel = view.findViewById<MaterialButton>(R.id.color_cancel)
        // a rotation while Set is in flight: the new button must not send a second Set
        if (first.isProtected && controller.committing) action.isEnabled = false
        model.events.observe(viewLifecycleOwner) { event ->
            if (event == null) return@observe
            model.consumeEvent()
            when (event) {
                is ColorEvent.Applied -> confirm(view)
                is ColorEvent.Refused -> {
                    action.isEnabled = true
                    reject(view, event.reason, event.brightness)
                }
                ColorEvent.WrongCode -> {
                    action.isEnabled = true
                    reject(view, getString(R.string.security_wrong_code))
                }
                ColorEvent.Committed -> {
                    model.visible = false
                    dismissAllowingStateLoss()
                }
            }
        }
        if (first.isProtected) {
            // nothing is sent live: Set asks for the passcode once and sends it all, Cancel (and dismiss) sends nothing
            action.setText(R.string.color_apply)
            cancel.isVisible = true
            cancel.setOnClickListener { dismissAllowingStateLoss() }
            action.setOnClickListener {
                if (controller.commit().isEmpty) dismissAllowingStateLoss() else askPasscode(view, commands, lookup)
            }
            if (model.askingPasscode) askPasscode(view, commands, lookup)
        } else {
            action.setText(R.string.color_done)
            action.setOnClickListener { dismissAllowingStateLoss() }
        }

        val picker = view.findViewById<ColorPickerView>(R.id.color_picker)
        val kelvin = view.findViewById<Slider>(R.id.color_kelvin)
        // what the header shows before anything was chosen: the colour the lamp has
        val deviceJson = DeviceJson.parse(first.jsonObject)
        val deviceColor = ColorValue.of(DeviceJson.lampColor(deviceJson), DeviceJson.lampKelvin(deviceJson))
        val chips = ColorChipRow(view.findViewById(R.id.color_chips))
        var whiteTab = false
        fun showChips() {
            // a light with colour and white offers the chips of the tab it shows
            val chipMode = if (mode == ColorLightMode.RGBWW) (if (whiteTab) ColorLightMode.WW else ColorLightMode.RGB) else mode
            val list = ColorPresets.chips(RecentColorStore.of(requireContext()).list(), chipMode)
            chips.bind(list, controller.chosen ?: deviceColor) { value ->
                controller.applyPreset(value)
                // moved by code: the listeners ignore it (fromUser is false), so nothing is sent twice
                when (value) {
                    is ColorValue.Rgb -> runCatching { picker.selectByHsvColor(value.argb) }
                    is ColorValue.Kelvin -> kelvin.value = value.value.toFloat().coerceIn(kelvin.valueFrom, kelvin.valueTo)
                }
                showHeader(view, controller.chosen ?: deviceColor)
                showChips()
            }
        }
        refreshChips = ::showChips
        picker.setColorListener(ColorListener { color, fromUser ->
            if (fromUser) {
                controller.onRgb(color)
                showHeader(view, controller.chosen)
            }
        })
        keepTouches(picker)

        val kelvinWrapper = view.findViewById<View>(R.id.color_kelvin_wrapper)
        setUpKelvinTrack(view, kelvin)

        // a light with colour and white shows one of them at a time; the others show what they have
        val toggle = view.findViewById<MaterialButtonToggleGroup>(R.id.color_mode)
        fun showTab(white: Boolean) {
            picker.isVisible = mode.hasPalette && (mode != ColorLightMode.RGBWW || !white)
            kelvinWrapper.isVisible = mode.hasKelvin && (mode != ColorLightMode.RGBWW || white)
        }
        if (mode == ColorLightMode.RGBWW) {
            val white = model.whiteTab ?: DeviceJson.lampIsWhiteMode(DeviceJson.parse(first.jsonObject))
            toggle.isVisible = true
            toggle.clearOnButtonCheckedListeners()
            toggle.check(if (white) R.id.color_mode_white else R.id.color_mode_colour)
            toggle.addOnButtonCheckedListener { _, id, checked ->
                if (!checked) return@addOnButtonCheckedListener
                val isWhite = id == R.id.color_mode_white
                model.whiteTab = isWhite
                showTab(isWhite)
                whiteTab = isWhite
                showChips()
            }
            showTab(white)
            whiteTab = white
        } else {
            showTab(false)
        }

        kelvin.clearOnChangeListeners()
        kelvin.clearOnSliderTouchListeners()
        kelvin.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                controller.onKelvin(value.toInt())
                showHeader(view, controller.chosen)
            }
        }
        kelvin.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}

            override fun onStopTrackingTouch(slider: Slider) {
                controller.release()
            }
        })
        keepTouches(kelvin)
        showHeader(view, controller.chosen ?: deviceColor)
        showChips()

        val brightness = view.findViewById<Slider>(R.id.color_brightness)
        brightness.setLabelFormatter { value -> getString(R.string.detail_level_value, value.toInt()) }
        brightness.value = controller.brightness.toFloat()
        brightness.clearOnChangeListeners()
        brightness.clearOnSliderTouchListeners()
        brightness.addOnChangeListener { _, value, fromUser ->
            if (fromUser) controller.brightnessMoved(value.toInt())
        }
        brightness.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {
                controller.brightnessStarted()
            }

            override fun onStopTrackingTouch(slider: Slider) {
                controller.brightnessReleased()
            }
        })
        keepTouches(brightness)

        view.findViewById<MaterialButton>(R.id.color_night).setOnClickListener { startLight(view) { commands.night(it, controller.lightOutcome) } }
        view.findViewById<MaterialButton>(R.id.color_full).setOnClickListener { startLight(view) { commands.full(it, controller.lightOutcome) } }
    }

    /** Asks for the passcode of Set. Only the flag is kept over a rotation; the entered text goes straight to the commands. */
    private fun askPasscode(root: View, commands: ColorCommands, lookup: () -> DevicesInfo?) {
        passcodeDialog?.dismiss()
        model.askingPasscode = true
        val title = getString(R.string.welcome_remote_server_password)
        passcodeDialog = DialogFactory.password(
            requireContext(), title, null, title, getString(android.R.string.ok), getString(android.R.string.cancel),
            Consumer { password ->
                model.askingPasscode = false
                passcodeDialog = null
                val device = lookup()
                val ctl = controller
                if (device == null || ctl == null) {
                    reject(root, "")
                    return@Consumer
                }
                val commit = ctl.commit()
                root.findViewById<View>(R.id.color_result).isVisible = false
                root.findViewById<View>(R.id.color_action).isEnabled = false
                root.announceForAccessibility(getString(R.string.color_sending))
                val outcome = ctl.beginCommit(commit)
                try {
                    commands.sendAuthorized(device, commit.value, commit.brightness, commit.brightnessChanged, password, outcome)
                } catch (e: Exception) {
                    // no result will come: give Set back
                    ctl.abortCommit()
                    root.findViewById<View>(R.id.color_action).isEnabled = true
                    reject(root, "")
                }
            },
            null,
            Runnable {
                model.askingPasscode = false
                passcodeDialog = null
            }
        )
    }

    /** The gradient behind the transparent kelvin track: inset by the side padding of the slider, mirrored in RTL. */
    private fun setUpKelvinTrack(root: View, slider: Slider) {
        val track = root.findViewById<View>(R.id.color_kelvin_track)
        // the view's own direction is not resolved yet in onViewCreated; the configuration's is
        val rtl = root.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val stops = intArrayOf(0, 25, 50, 75, 100).map { KelvinColors.at(it) }.toIntArray()
        track.background = GradientDrawable(
            if (rtl) GradientDrawable.Orientation.RIGHT_LEFT else GradientDrawable.Orientation.LEFT_RIGHT, stops
        ).apply { cornerRadius = 8f * root.resources.displayMetrics.density }
        slider.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val pad = slider.trackSidePadding
            val lp = track.layoutParams as ViewGroup.MarginLayoutParams
            if (lp.marginStart != pad || lp.marginEnd != pad) {
                lp.marginStart = pad
                lp.marginEnd = pad
                track.layoutParams = lp
            }
        }
    }

    /**
     * The sheet drags, and so does the scroll view in it, on every vertical move: a drag on the palette moved the sheet
     * and the palette got ACTION_CANCEL, so the selection stopped following the finger. While a finger is on the
     * palette or the slider the sheet is not draggable and the parents do not intercept; the handle still drags.
     * The end of the touch is a release: the chosen value goes out as the final one.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun keepTouches(target: View) {
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    behavior()?.isDraggable = false
                }
                MotionEvent.ACTION_UP -> {
                    behavior()?.isDraggable = true
                    // after the view took the event, so its last position is the chosen colour
                    // the slider releases from its own touch listener
                    if (v !is Slider) v.post { controller?.release() }
                }
                MotionEvent.ACTION_CANCEL -> behavior()?.isDraggable = true
            }
            false
        }
    }

    private fun startLight(root: View, command: (DevicesInfo) -> Unit) {
        val device = device() ?: return
        controller?.startLight()
        root.findViewById<View>(R.id.color_result).isVisible = false
        command(device)
    }

    /** The always visible current colour: the dot and its name (a kelvin value shows the colour of its track). */
    private fun showHeader(root: View, value: ColorValue?) {
        val dot = ColorChipRow.dot(root, value?.let { ColorChipRow.swatchColor(it) })
        root.findViewById<ImageView>(R.id.color_swatch).setImageDrawable(dot)
        val name = if (value == null) getString(R.string.color_unknown) else getString(ColorNames.of(value))
        val text = getString(R.string.color_current, name)
        root.findViewById<TextView>(R.id.color_current).text = text
        root.findViewById<ImageView>(R.id.color_swatch).contentDescription = text
    }

    private fun behavior() = (dialog as? BottomSheetDialog)?.behavior

    private fun confirm(root: View) {
        root.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP)
        showResult(root, getString(R.string.color_applied))
        // the value is recorded by now: it is a chip of its own
        refreshChips?.invoke()
    }

    private fun showResult(root: View, text: String) {
        root.findViewById<TextView>(R.id.color_result).apply {
            this.text = text
            isVisible = true
        }
    }

    private fun reject(root: View, reason: String, brightness: Boolean = false) {
        root.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.KEYBOARD_TAP)
        val text = when {
            brightness && reason.isEmpty() -> getString(R.string.error_brightness)
            brightness -> getString(R.string.error_brightness_reason, reason)
            reason.isEmpty() -> getString(R.string.error_color)
            else -> getString(R.string.error_color_reason, reason)
        }
        // an error is announced once, by the Snackbar; a stale "Applied" line must not stay beside it
        root.findViewById<View>(R.id.color_result).isVisible = false
        Snackbar.make(root, text, Snackbar.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        // a rebuild (rotation) keeps the state in the ViewModel: what waits for its pause goes out now
        controller?.flush()
        // dismiss, not cancel: the cancel listener would clear the flag that makes a rotation ask again
        passcodeDialog?.dismiss()
        passcodeDialog = null
        refreshChips = null
        // super calls onDismiss by hand when the sheet was not dismissed (the activity finishes): the final goes out
        // through the sender, so it is dropped only after that
        super.onDestroyView()
        // the page view can go while the page fragment lives on; a sheet without its page must not stay (a rotation keeps it)
        if (activity?.isChangingConfigurations != true) dismissAllowingStateLoss()
        controller?.sender = null
    }

    override fun onDismiss(dialog: DialogInterface) {
        // DialogFragment.onDestroyView calls this by hand on a rotation, which is no dismiss
        if (activity?.isChangingConfigurations != true) {
            model.visible = false
            controller?.finish()
        }
        super.onDismiss(dialog)
    }

    companion object {
        const val TAG = "ColorLightSheet"
        private const val ARG_IDX = "idx"

        fun newInstance(idx: Int): ColorLightSheet = ColorLightSheet().apply {
            arguments = Bundle().apply { putInt(ARG_IDX, idx) }
        }

        /** Opens the sheet of device [idx] on [page], which must be a [ColorLightHost]. Does nothing while one is open. */
        @JvmStatic
        fun show(page: Fragment, idx: Int) {
            if (page !is ColorLightHost || !page.isAdded) return
            val fm = page.childFragmentManager
            if (fm.isStateSaved || fm.isDestroyed) return
            SheetShow.show(fm, newInstance(idx), TAG)
        }
    }
}
