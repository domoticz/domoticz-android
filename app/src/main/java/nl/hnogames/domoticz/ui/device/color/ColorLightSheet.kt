package nl.hnogames.domoticz.ui.device.color

import android.annotation.SuppressLint
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.slider.Slider
import com.google.android.material.snackbar.Snackbar
import com.skydoves.colorpickerview.ColorPickerView
import com.skydoves.colorpickerview.listeners.ColorListener
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import nl.hnogames.domoticz.ui.device.detail.SheetShow
import nl.hnogames.domoticzapi.Containers.DevicesInfo

/**
 * Bottom sheet to set the colour of a colour light: the palette for RGB, a kelvin slider (0..100) for WW, both for RGBWW,
 * and the Night and Full light buttons. Only the idx is kept in the arguments; the sheet asks its page ([ColorLightHost])
 * for the device again, so it survives a rebuild of the process, and closes when the page or the device is gone.
 */
class ColorLightSheet : BottomSheetDialogFragment() {
    private var session: ColorSession? = null
    /** The colour of the last value sent, for the swatch of the result row; null for white or a temperature. */
    private var shownColor: Int? = null
    /** The colour of the final value that is waiting for its answer (the swatch shows what was sent, not what came later). */
    private var pendingColor: Int? = null
    /** Set while the sheet closes: the result of the last value is then shown by the page, not by a sheet that is going away. */
    private var closing = false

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
        // the page is kept here, not asked again: the final value goes out while the sheet is being dismissed
        val lookup = { host.colorLightDevice(idx) }
        shownColor = DeviceJson.lampColor(DeviceJson.parse(first.jsonObject))
        session = ColorSession(first.isProtected, SystemClock::elapsedRealtime, mainScheduler, { host.colorSync()?.refreshDevice(idx) }) { value, final ->
            shownColor = (value as? ColorValue.Rgb)?.argb?.takeIf { it != ColorCommands.WHITE }
            if (final) {
                pendingColor = shownColor
                view?.findViewById<View>(R.id.color_status)?.isVisible = false
            }
            lookup()?.let { commands.send(it, value, final, if (final) colorOutcome(value) else null) }
        }

        val picker = view.findViewById<ColorPickerView>(R.id.color_picker)
        picker.isVisible = mode.hasPalette
        picker.setColorListener(ColorListener { color, fromUser -> if (fromUser) session?.onRgb(color) })
        keepTouches(picker)

        view.findViewById<View>(R.id.color_kelvin_wrapper).isVisible = mode.hasKelvin
        val kelvin = view.findViewById<Slider>(R.id.color_kelvin)
        kelvin.addOnChangeListener { _, value, fromUser ->
            if (fromUser) session?.onKelvin(value.toInt())
        }
        kelvin.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}

            override fun onStopTrackingTouch(slider: Slider) {
                session?.release()
            }
        })
        keepTouches(kelvin)

        view.findViewById<MaterialButton>(R.id.color_night).setOnClickListener { startLight(view) { commands.night(it, lightOutcome) } }
        view.findViewById<MaterialButton>(R.id.color_full).setOnClickListener { startLight(view) { commands.full(it, lightOutcome) } }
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
                    if (v !is Slider) v.post { session?.release() }
                }
                MotionEvent.ACTION_CANCEL -> behavior()?.isDraggable = true
            }
            false
        }
    }

    private fun startLight(root: View, command: (DevicesInfo) -> Unit) {
        val device = device() ?: return
        pendingColor = null
        session?.cancelLive()
        root.findViewById<View>(R.id.color_status).isVisible = false
        command(device)
    }

    private fun behavior() = (dialog as? BottomSheetDialog)?.behavior

    /** The result of the final colour [value]: a failure clears only that value from the session. */
    private fun colorOutcome(value: ColorValue): ColorOutcome = object : ColorOutcome {
        override fun onResult(ok: Boolean, reason: String): Boolean {
            if (!ok) session?.rejected(value)
            return show(ok, reason)
        }
    }

    /** The result of the night or full light: an accepted one drops the pending colour, a failed one never marks a colour refused. */
    private val lightOutcome = object : ColorOutcome {
        override fun onResult(ok: Boolean, reason: String): Boolean {
            if (ok) session?.reset()
            return show(ok, reason)
        }
    }

    private fun show(ok: Boolean, reason: String): Boolean {
        val root = view?.takeUnless { closing } ?: return false
        if (ok) confirm(root) else reject(root, reason)
        return true
    }

    private fun confirm(root: View) {
        root.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP)
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setStroke(
                (root.resources.displayMetrics.density).toInt().coerceAtLeast(1),
                MaterialColors.getColor(root, com.google.android.material.R.attr.colorOutline, Color.GRAY)
            )
            val color = pendingColor
            setColor(color?.or(OPAQUE) ?: MaterialColors.getColor(root, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY))
        }
        root.findViewById<ImageView>(R.id.color_swatch).setImageDrawable(dot)
        root.findViewById<TextView>(R.id.color_caption).setText(R.string.color_applied)
        root.findViewById<View>(R.id.color_status).isVisible = true
    }

    private fun reject(root: View, reason: String) {
        root.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.KEYBOARD_TAP)
        root.findViewById<View>(R.id.color_status).isVisible = false
        val text = if (reason.isEmpty()) getString(R.string.error_color) else getString(R.string.error_color_reason, reason)
        Snackbar.make(root, text, Snackbar.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        // a rebuild (rotation) keeps no state of the sheet: what waits for its pause goes out now
        session?.flush()
        session = null
        super.onDestroyView()
    }

    override fun onDismiss(dialog: DialogInterface) {
        closing = true
        session?.finish()
        session = null
        super.onDismiss(dialog)
    }

    companion object {
        const val TAG = "ColorLightSheet"
        private const val ARG_IDX = "idx"
        private const val OPAQUE = 0xFF000000.toInt()

        private val mainHandler = Handler(Looper.getMainLooper())
        private val mainScheduler = object : DebounceScheduler {
            override fun schedule(delayMs: Long, task: Runnable) {
                mainHandler.postDelayed(task, delayMs)
            }

            override fun cancel(task: Runnable) {
                mainHandler.removeCallbacks(task)
            }
        }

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
