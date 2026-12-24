package nl.hnogames.domoticz.ui.routines

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R

/**
 * A small, still map of one place with its radius as a circle, or, when there is no usable maps key or no Play Services (or no place yet),
 * a text with the coordinates. It never crashes for a missing map.
 *
 * The [MapView] is made in code, only for a usable key, and follows the lifecycle of the view of [fragment]. Its own state is never saved
 * (onCreate gets null): a saved map bundle can fail to unparcel after process death, and the place lives in the fragment's state anyway.
 * All gestures are off. The camera is moved only after the map has a size ("Map size can't be 0").
 */
class StarterPlaceMap(private val fragment: Fragment, private val container: FrameLayout, private val fallback: TextView) : DefaultLifecycleObserver {
    private var mapView: MapView? = null
    private var map: GoogleMap? = null
    private var circle: Circle? = null
    private var lat: Double? = null
    private var lng: Double? = null
    private var radius = StarterRadius.DEFAULT
    private var fitted: Triple<Double, Double, Int>? = null

    /** False when no map can be shown (no usable key, no Play Services, or it failed). */
    val available: Boolean get() = mapView != null

    init {
        val ctx = fragment.requireContext()
        if (StarterAddPlace.mapsKeyUsable(ctx.getString(R.string.google_maps_key)) &&
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(ctx) == ConnectionResult.SUCCESS
        ) {
            try {
                val view = MapView(ctx)
                view.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                container.addView(view)
                mapView = view
                fragment.viewLifecycleOwner.lifecycle.addObserver(this)
            } catch (e: Exception) {
                mapView = null
            }
        }
    }

    /** Shows [latitude], [longitude] and [metres]; [fallbackText] is what the text shows when the map cannot. */
    fun show(latitude: Double?, longitude: Double?, metres: Int, fallbackText: String) {
        lat = latitude
        lng = longitude
        radius = metres
        val place = latitude != null && longitude != null && StarterAddPlace.validCoordinates(latitude, longitude)
        val mapShown = place && mapView != null
        container.visibility = if (mapShown) View.VISIBLE else View.GONE
        fallback.visibility = if (mapShown) View.GONE else View.VISIBLE
        fallback.text = fallbackText
        if (mapShown) draw()
    }

    private fun draw() {
        val g = map ?: return
        val la = lat ?: return
        val ln = lng ?: return
        try {
            val centre = LatLng(la, ln)
            val c = circle
            if (c == null) {
                val stroke = MaterialColors.getColor(container, androidx.appcompat.R.attr.colorPrimary)
                circle = g.addCircle(
                    CircleOptions().center(centre).radius(radius.toDouble()).strokeColor(stroke).strokeWidth(4f)
                        .fillColor(ColorUtils.setAlphaComponent(stroke, 0x33))
                )
            } else {
                c.center = centre
                c.radius = radius.toDouble()
            }
            val key = Triple(la, ln, radius)
            if (fitted == key) return
            val view = mapView ?: return
            view.doOnLayout {
                // only with a size: before layout the camera update throws "Map size can't be 0"
                val w = view.width
                val h = view.height
                val pad = (24 * view.resources.displayMetrics.density).toInt()
                if (w <= 2 * pad || h <= 2 * pad || map !== g) return@doOnLayout
                try {
                    val b = StarterAddPlace.bounds(la, ln, radius)
                    g.moveCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds(LatLng(b.south, b.west), LatLng(b.north, b.east)), w, h, pad))
                    fitted = key
                } catch (e: Exception) {
                    // the map is not ready for the camera yet; the next draw tries again
                }
            }
        } catch (e: Exception) {
            // a map that fails must not take the screen down
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        val view = mapView ?: return
        view.onCreate(null)
        view.getMapAsync { g ->
            map = g
            g.uiSettings.apply {
                setAllGesturesEnabled(false)
                isZoomControlsEnabled = false
                isMapToolbarEnabled = false
                isCompassEnabled = false
                isMyLocationButtonEnabled = false
            }
            draw()
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        mapView?.onStart()
    }

    override fun onResume(owner: LifecycleOwner) {
        mapView?.onResume()
    }

    override fun onPause(owner: LifecycleOwner) {
        mapView?.onPause()
    }

    override fun onStop(owner: LifecycleOwner) {
        mapView?.onStop()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        mapView?.onDestroy()
        mapView = null
        map = null
        circle = null
    }
}
