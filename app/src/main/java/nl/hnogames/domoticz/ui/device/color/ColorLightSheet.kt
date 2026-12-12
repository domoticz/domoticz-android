package nl.hnogames.domoticz.ui.device.color

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.content.DialogInterface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import com.skydoves.colorpickerview.ColorPickerView
import com.skydoves.colorpickerview.listeners.ColorListener
import nl.hnogames.domoticz.R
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
        session = ColorSession(first.isProtected, SystemClock::elapsedRealtime, mainScheduler) { value, final ->
            lookup()?.let { commands.send(it, value, final) }
        }

        val picker = view.findViewById<ColorPickerView>(R.id.color_picker)
        picker.isVisible = mode.hasPalette
        picker.setColorListener(ColorListener { color, fromUser -> if (fromUser) session?.onRgb(color) })

        view.findViewById<View>(R.id.color_kelvin_wrapper).isVisible = mode.hasKelvin
        view.findViewById<Slider>(R.id.color_kelvin).addOnChangeListener { _, value, fromUser ->
            if (fromUser) session?.onKelvin(value.toInt())
        }

        view.findViewById<MaterialButton>(R.id.color_night).setOnClickListener { lookup()?.let(commands::night) }
        view.findViewById<MaterialButton>(R.id.color_full).setOnClickListener { lookup()?.let(commands::full) }
    }

    override fun onDestroyView() {
        // a rebuild (rotation) keeps no state of the sheet: what waits for its pause goes out now
        session?.flush()
        session = null
        super.onDestroyView()
    }

    override fun onDismiss(dialog: DialogInterface) {
        session?.finish()
        session = null
        super.onDismiss(dialog)
    }

    companion object {
        const val TAG = "ColorLightSheet"
        private const val ARG_IDX = "idx"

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
