package nl.hnogames.domoticz.ui.triggers

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import nl.hnogames.domoticz.R
import java.util.Locale

/**
 * The place preview shared by the add flow and the place sheet (layout view_place_radius): the map or its text fallback, the radius in
 * metres, the slider and "Enter exact". It holds no state of its own; the owner calls [render] with what to show.
 *
 * The slider works on integer positions 0..[TriggerAddPlace.SLIDER_MAX] (the radius scale is logarithmic). The value is always set from an
 * integer, because a Slider throws on a value that is off its step.
 */
class TriggerPlaceRadiusView(
    fragment: Fragment,
    root: View,
    /** The slider moves: [position] is the new one (live, also while dragging). */
    private val onSlide: (position: Int) -> Unit,
    /** The user is done with the slider (finger lifted, or a keyboard / accessibility step). */
    private val onSlideDone: (position: Int) -> Unit,
    onExact: () -> Unit,
) {
    private val slider = root.findViewById<Slider>(R.id.place_slider)
    private val value = root.findViewById<TextView>(R.id.place_radius_value)
    private val map = TriggerPlaceMap(fragment, root.findViewById<FrameLayout>(R.id.place_map_container), root.findViewById(R.id.place_fallback))
    private val context = root.context
    private var rendering = false
    private var touching = false

    init {
        slider.setLabelFormatter { context.getString(R.string.trigger_place_metres, TriggerAddPlace.metresAt(it.toInt())) }
        slider.addOnChangeListener { _, v, fromUser ->
            if (rendering || !fromUser) return@addOnChangeListener
            onSlide(v.toInt())
            if (!touching) onSlideDone(v.toInt())
        }
        slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {
                touching = true
            }

            override fun onStopTrackingTouch(slider: Slider) {
                touching = false
                onSlideDone(slider.value.toInt())
            }
        })
        root.findViewById<MaterialButton>(R.id.place_exact).setOnClickListener { onExact() }
    }

    /** Shows the place ([lat], [lng]; null: none) with [metres] on the text and the circle, and the slider at [position]. */
    fun render(lat: Double?, lng: Double?, metres: Int, position: Int) {
        value.text = context.getString(R.string.trigger_place_metres, metres)
        val p = position.coerceIn(0, TriggerAddPlace.SLIDER_MAX)
        // a slide in progress already shows the new position
        if (!touching && slider.value.toInt() != p) {
            rendering = true
            slider.value = p.toFloat()
            rendering = false
        }
        val text = if (lat != null && lng != null) {
            context.getString(
                R.string.trigger_place_coordinates, String.format(Locale.ROOT, "%.5f", lat), String.format(Locale.ROOT, "%.5f", lng)
            ) + "\n" + context.getString(R.string.trigger_place_metres, metres) +
                (if (map.available) "" else "\n" + context.getString(R.string.trigger_place_map_unavailable))
        } else context.getString(R.string.trigger_place_none)
        map.show(lat, lng, metres, text)
    }
}
