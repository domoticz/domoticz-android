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
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import nl.hnogames.domoticz.ui.device.card.SendDebouncer
import nl.hnogames.domoticz.ui.device.card.controls.DropdownSelectorBinder
import nl.hnogames.domoticz.ui.device.card.controls.SegmentedSelectorBinder
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

private val mainHandler = Handler(Looper.getMainLooper())

/** A debouncer on the main thread (700ms of quiet, see [SendDebouncer]) for a level or a setpoint stop that is set by keys or the accessibility actions. */
private fun mainDebouncer(onSend: (Int) -> Unit) = SendDebouncer(
    clock = { SystemClock.uptimeMillis() },
    scheduler = object : DebounceScheduler {
        override fun schedule(delayMs: Long, task: Runnable) {
            mainHandler.postDelayed(task, delayMs)
        }

        override fun cancel(task: Runnable) {
            mainHandler.removeCallbacks(task)
        }
    },
    onSend = onSend
)

private fun liveEdit() = LiveEdit({ SystemClock.uptimeMillis() })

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
        val edit = liveEdit()
        val debouncer = mainDebouncer { raw ->
            edit.sent()
            send?.invoke(DetailIntent.Level(raw))
        }
    }

    override fun create(parent: ViewGroup): View {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_detail_level, parent, false)
        val holder = Holder()
        view.tag = holder
        val slider = view.findViewById<Slider>(R.id.detail_level_slider)
        slider.setLabelFormatter { value -> view.context.getString(R.string.detail_level_value, LevelSliderMath.percent(value.toInt(), holder.deviceMax)) }
        slider.addOnChangeListener { s, value, fromUser ->
            showPercent(view, s, holder)
            if (fromUser && !holder.edit.dragging) holder.debouncer.submit(LevelSliderMath.toRaw(value, holder.deviceMax))
        }
        slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(s: Slider) {
                holder.edit.dragging = true
                holder.debouncer.cancel()
            }

            override fun onStopTrackingTouch(s: Slider) {
                holder.edit.dragging = false
                holder.debouncer.cancel()
                holder.edit.sent()
                holder.send?.invoke(DetailIntent.Level(LevelSliderMath.toRaw(s.value, holder.deviceMax)))
            }
        })
        return view
    }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val level = model.level ?: return
        val holder = view.tag as Holder
        holder.send = send
        holder.deviceMax = level.max
        val slider = view.findViewById<Slider>(R.id.detail_level_slider)
        val max = LevelSliderMath.sliderMax(level.max).toFloat()
        val wanted = LevelSliderMath.toSlider(level.raw, level.max)
        if (holder.edit.busy(holder.debouncer.pending != null)) {
            if (wanted == slider.value) holder.edit.settled()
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
        (view.tag as? Holder)?.debouncer?.flush()
    }

    private fun showPercent(view: View, slider: Slider, holder: Holder) {
        val percent = LevelSliderMath.percent(slider.value.toInt(), holder.deviceMax)
        view.findViewById<TextView>(R.id.detail_level_value).text = view.context.getString(R.string.detail_level_value, percent)
        ViewCompat.setStateDescription(slider, view.context.getString(R.string.percent_state, percent))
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
        var input = SetpointInput.READ_ONLY

        /** The stop of the model, and the stop the user picked that is not applied by the device yet. */
        var modelIndex = 0
        var modelValueKnown = false
        var edit: Int? = null
        var send: ((DetailIntent) -> Unit)? = null
        val live = liveEdit()
        val debouncer = mainDebouncer { index -> sendIndex(index) }

        fun sendIndex(index: Int) {
            val s = spec ?: return
            // back on the value the device has: nothing to send
            if (modelValueKnown && index == modelIndex) return
            live.sent()
            send?.invoke(DetailIntent.Setpoint(s.valueAt(index)))
        }
    }

    override fun create(parent: ViewGroup): View {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_detail_setpoint, parent, false)
        val holder = Holder()
        view.tag = holder
        val slider = view.findViewById<Slider>(R.id.detail_setpoint_slider)
        slider.setLabelFormatter { value -> holder.spec?.let { it.format(it.valueAt(value.toInt())) + holder.unit }.orEmpty() }
        slider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) userMoved(view, holder, value.toInt())
        }
        slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(s: Slider) {
                holder.live.dragging = true
                holder.debouncer.cancel()
            }

            override fun onStopTrackingTouch(s: Slider) {
                holder.live.dragging = false
                holder.debouncer.cancel()
                holder.edit?.let { if (holder.input == SetpointInput.LIVE) holder.sendIndex(it) }
            }
        })
        view.findViewById<View>(R.id.detail_setpoint_minus).setOnClickListener { step(view, holder, -1) }
        view.findViewById<View>(R.id.detail_setpoint_plus).setOnClickListener { step(view, holder, 1) }
        view.findViewById<View>(R.id.detail_setpoint_set).setOnClickListener {
            holder.edit?.let { holder.sendIndex(it) }
        }
        return view
    }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val control = layout.setpoint ?: return
        val holder = view.tag as Holder
        val context = view.context
        holder.send = send
        holder.input = SetpointInput.of(layout, model)
        val sign = temperatureSign(context)
        holder.unit = " " + control.unit.orEmpty().ifEmpty { UsefulBits.getDegreeSymbol().toString() + sign }
        val prefs = SharedPrefUtil(context)
        val spec = SetpointMath.spec(control, prefs.getTemperatureSetMin(sign).toDouble(), prefs.getTemperatureSetMax(sign).toDouble())
        holder.spec = spec
        holder.modelValueKnown = !control.value.isNaN()
        holder.modelIndex = spec.indexOf(control.value)

        // what the user is doing wins over the refresh until it is sent (live) or set (confirm), and the device caught up
        val edit = holder.edit
        if (edit != null) {
            val keep = when (holder.input) {
                SetpointInput.LIVE -> holder.live.busy(holder.debouncer.pending != null)
                SetpointInput.CONFIRM -> true
                SetpointInput.READ_ONLY -> false
            }
            if (edit == holder.modelIndex && holder.modelValueKnown) {
                holder.live.settled()
                holder.edit = null
            } else if (!keep) holder.edit = null
        }
        render(view, holder)
    }

    override fun flush(view: View) {
        (view.tag as? Holder)?.let { if (it.input == SetpointInput.LIVE) it.debouncer.flush() }
    }

    private fun step(view: View, holder: Holder, direction: Int) {
        val spec = holder.spec ?: return
        userMoved(view, holder, ((holder.edit ?: holder.modelIndex) + direction).coerceIn(0, spec.steps))
    }

    private fun userMoved(view: View, holder: Holder, index: Int) {
        val spec = holder.spec ?: return
        if (holder.input == SetpointInput.READ_ONLY) return
        holder.edit = index.coerceIn(0, spec.steps)
        render(view, holder)
        if (holder.input == SetpointInput.LIVE && !holder.live.dragging) {
            holder.debouncer.submit(holder.edit!!)
        }
    }

    private fun render(view: View, holder: Holder) {
        val spec = holder.spec ?: return
        val editable = holder.input != SetpointInput.READ_ONLY
        val index = holder.edit ?: holder.modelIndex
        val text = view.findViewById<TextView>(R.id.detail_setpoint_value)
        text.text = if (holder.edit == null && !holder.modelValueKnown) "—" else spec.format(spec.valueAt(index)) + holder.unit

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
        set.visibility = if (holder.input == SetpointInput.CONFIRM) View.VISIBLE else View.GONE
        set.isEnabled = holder.edit != null && !(holder.modelValueKnown && holder.edit == holder.modelIndex)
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
    override fun create(parent: ViewGroup): View = LayoutInflater.from(parent.context).inflate(R.layout.item_detail_follow, parent, false)

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        view.setOnClickListener(null)
        view.setOnClickListener { send(DetailIntent.FollowSchedule) }
    }
}
