package nl.hnogames.domoticz.ui.device.detail

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import nl.hnogames.domoticz.ui.device.card.controls.DropdownSelectorBinder
import nl.hnogames.domoticz.ui.device.card.controls.SegmentedSelectorBinder
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

private val mainHandler = Handler(Looper.getMainLooper())

/** Runs the 700ms debounce of a level or a setpoint stop (see SendDebouncer) on the main thread. */
private val mainScheduler = object : DebounceScheduler {
    override fun schedule(delayMs: Long, task: Runnable) {
        mainHandler.postDelayed(task, delayMs)
    }

    override fun cancel(task: Runnable) {
        mainHandler.removeCallbacks(task)
    }
}

/**
 * The level slider of dimmers, colour lights and % blinds, on the device's own scale (capped at 100, see
 * [LevelSliderMath]). A level is sent when the thumb is released, or after a pause when it was moved by keys or
 * TalkBack; the label shows the percentage of the thumb. A refresh of the device does not move the thumb while the
 * user holds it, while a level waits to be sent, or right after a send.
 */
internal object LevelSliderBinder : DetailSectionBinder {
    private class Holder {
        var deviceMax = LevelSliderMath.DEFAULT_MAX
        var send: ((DetailIntent) -> Unit)? = null
        val state = LevelEditState({ SystemClock.uptimeMillis() }, mainScheduler) { raw -> send?.invoke(DetailIntent.Level(raw)) }
    }

    override fun create(parent: ViewGroup): View {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_detail_level, parent, false)
        val holder = Holder()
        view.tag = holder
        val slider = view.findViewById<Slider>(R.id.detail_level_slider)
        // the label formatter is what TalkBack announces as the value, so no state description besides it
        slider.setLabelFormatter { value -> view.context.getString(R.string.detail_level_value, LevelSliderMath.percent(value.toInt(), holder.deviceMax)) }
        slider.addOnChangeListener { s, value, fromUser ->
            showPercent(view, s, holder)
            if (fromUser) holder.state.movedByUser(LevelSliderMath.toRaw(value, holder.deviceMax))
        }
        slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(s: Slider) = holder.state.dragStarted()

            override fun onStopTrackingTouch(s: Slider) = holder.state.dragStopped(LevelSliderMath.toRaw(s.value, holder.deviceMax))
        })
        // a release that is never delivered (the view goes away under the finger) must not hold the thumb for good
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit

            override fun onViewDetachedFromWindow(v: View) = holder.state.dragAbandoned()
        })
        return view
    }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val level = model.level ?: return
        val holder = view.tag as Holder
        holder.send = send
        holder.state.isProtected = model.isProtected
        holder.deviceMax = level.max
        val slider = view.findViewById<Slider>(R.id.detail_level_slider)
        val max = LevelSliderMath.sliderMax(level.max).toFloat()
        val wanted = LevelSliderMath.toSlider(level.raw, level.max)
        if (holder.state.keepsUserValue(wanted == slider.value)) {
            if (slider.valueTo != max) {
                slider.valueTo = max
                if (slider.value > max) slider.value = max
            }
        } else {
            if (slider.valueTo != max) slider.valueTo = max
            if (slider.value != wanted) slider.value = wanted
        }
        showPercent(view, slider, holder)
    }

    override fun flush(view: View) {
        (view.tag as? Holder)?.state?.teardown()
    }

    private fun showPercent(view: View, slider: Slider, holder: Holder) {
        val percent = LevelSliderMath.percent(slider.value.toInt(), holder.deviceMax)
        view.findViewById<TextView>(R.id.detail_level_value).text = view.context.getString(R.string.detail_level_value, percent)
    }
}

/**
 * The setpoint of a thermostat or evohome zone: minus and plus around the value, and a slider, on the stops of
 * [SetpointMath.spec] (the device's own step and bounds, else the temperature preferences). See [SetpointInput] for
 * when a change is sent.
 */
internal object SetpointBinder : DetailSectionBinder {
    private class Holder {
        var spec: SetpointSpec? = null
        var unit: String = ""
        var send: ((DetailIntent) -> Unit)? = null
        val state = SetpointEditState({ SystemClock.uptimeMillis() }, mainScheduler) { index ->
            spec?.let { send?.invoke(DetailIntent.Setpoint(it.valueAt(index))) }
        }
    }

    override fun create(parent: ViewGroup): View {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_detail_setpoint, parent, false)
        val holder = Holder()
        view.tag = holder
        val slider = view.findViewById<Slider>(R.id.detail_setpoint_slider)
        // the label formatter is what TalkBack announces as the value (formatted temperature and unit)
        slider.setLabelFormatter { value -> holder.spec?.let { it.format(it.valueAt(value.toInt())) + holder.unit }.orEmpty() }
        slider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) userMoved(view, holder, value.toInt())
        }
        slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(s: Slider) = holder.state.dragStarted()

            override fun onStopTrackingTouch(s: Slider) = holder.state.dragStopped()
        })
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit

            override fun onViewDetachedFromWindow(v: View) = holder.state.dragAbandoned()
        })
        view.findViewById<View>(R.id.detail_setpoint_minus).setOnClickListener { step(view, holder, -1) }
        view.findViewById<View>(R.id.detail_setpoint_plus).setOnClickListener { step(view, holder, 1) }
        view.findViewById<View>(R.id.detail_setpoint_set).setOnClickListener { holder.state.setPressed() }
        return view
    }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val control = layout.setpoint ?: return
        val holder = view.tag as Holder
        val context = view.context
        holder.send = send
        val sign = temperatureSign(context)
        holder.unit = " " + control.unit.orEmpty().ifEmpty { UsefulBits.getDegreeSymbol().toString() + sign }
        val prefs = SharedPrefUtil(context)
        val spec = SetpointMath.spec(control, prefs.getTemperatureSetMin(sign).toDouble(), prefs.getTemperatureSetMax(sign).toDouble())
        holder.spec = spec
        holder.state.onModel(SetpointInput.of(layout, model), spec.indexOf(control.value), control.value)
        render(view, holder)
    }

    override fun flush(view: View) {
        (view.tag as? Holder)?.state?.teardown()
    }

    private fun step(view: View, holder: Holder, direction: Int) {
        userMoved(view, holder, holder.state.shownIndex + direction)
    }

    private fun userMoved(view: View, holder: Holder, index: Int) {
        val spec = holder.spec ?: return
        holder.state.moved(index.coerceIn(0, spec.steps))
        render(view, holder)
    }

    private fun render(view: View, holder: Holder) {
        val spec = holder.spec ?: return
        val state = holder.state
        val editable = state.input != SetpointInput.READ_ONLY
        val index = state.shownIndex
        val text = view.findViewById<TextView>(R.id.detail_setpoint_value)
        val shown = state.shownValue { spec.valueAt(it) }
        text.text = if (shown == null) "—" else spec.format(shown) + holder.unit

        val minus = view.findViewById<MaterialButton>(R.id.detail_setpoint_minus)
        val plus = view.findViewById<MaterialButton>(R.id.detail_setpoint_plus)
        minus.isEnabled = editable && index > 0
        plus.isEnabled = editable && index < spec.steps

        val slider = view.findViewById<Slider>(R.id.detail_setpoint_slider)
        if (spec.steps <= 0) {
            slider.visibility = View.GONE
        } else {
            slider.visibility = View.VISIBLE
            if (slider.valueTo != spec.steps.toFloat()) {
                slider.value = 0f
                slider.valueTo = spec.steps.toFloat()
            }
            if (slider.value != index.toFloat()) slider.value = index.toFloat()
            slider.isEnabled = editable
        }

        val set = view.findViewById<View>(R.id.detail_setpoint_set)
        set.visibility = if (state.input == SetpointInput.CONFIRM) View.VISIBLE else View.GONE
        set.isEnabled = state.canSet()
    }

    /** The temperature unit letter of the server config ("C" when unknown), as the old setpoint dialog asked the preferences. */
    private fun temperatureSign(context: Context): String {
        val sign = runCatching { StaticHelper.getServerUtil(context).activeServer.getConfigInfo(context)?.tempSign }.getOrNull()
        return sign.orEmpty().ifEmpty { "C" }
    }
}

/**
 * The mode of a thermostat or evohome zone: a few short modes as joined buttons, more as a dropdown ([ModeStyle]), drawn
 * by the selector binders of the card. Sends the index of the mode.
 */
internal object ModeSelectorBinder : DetailSectionBinder {
    private class Holder(var style: DeviceControl.Selector.Style? = null)

    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_detail_mode, parent, false).also { it.tag = Holder() }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val modes = layout.modes ?: return
        val holder = view.tag as Holder
        val slot = view.findViewById<FrameLayout>(R.id.detail_mode_slot)
        val selector = ModeStyle.asSelector(modes)
        val binder = if (selector.style == DeviceControl.Selector.Style.SEGMENTED) SegmentedSelectorBinder else DropdownSelectorBinder
        if (holder.style != selector.style) {
            slot.removeAllViews()
            slot.addView(binder.create(slot))
            holder.style = selector.style
        }
        binder.bind(slot.getChildAt(0), selector, model) { _, index -> send(DetailIntent.Control(modes, index)) }
    }
}

/** The Follow schedule button of an evohome zone that is overridden. */
internal object FollowScheduleBinder : DetailSectionBinder {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_detail_follow, parent, false).also { it.tag = ClickGuard({ SystemClock.uptimeMillis() }) }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val guard = view.tag as ClickGuard
        view.setOnClickListener(null)
        // a double tap sends one command
        view.setOnClickListener { if (guard.allow()) send(DetailIntent.FollowSchedule) }
    }
}
