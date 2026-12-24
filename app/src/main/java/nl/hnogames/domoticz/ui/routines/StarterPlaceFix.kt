package nl.hnogames.domoticz.ui.routines

import android.content.Context
import android.location.LocationManager
import androidx.annotation.StringRes
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate

/**
 * One location fix for the place steps: a single request (at most 60 s old, for at most 20 s), no continuous updates. It is only started
 * from a user tap, and [cancel] must be called when the screen pauses; after [cancel] nothing is delivered any more.
 */
class StarterPlaceFix(context: Context, private val onFix: (Double, Double) -> Unit, private val onNone: () -> Unit) {
    private val app = context.applicationContext
    private var source: CancellationTokenSource? = null
    private var generation = 0

    val running: Boolean get() = source != null

    /** Starts a fix; false when the foreground location permission is missing (nothing is started then). */
    fun start(): Boolean {
        if (running) return true
        if (!PermissionGate.hasForeground(app, Feature.GEOFENCE)) return false
        val mine = ++generation
        val cts = CancellationTokenSource()
        try {
            val request = CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setMaxUpdateAgeMillis(MAX_AGE_MS)
                .setDurationMillis(DURATION_MS)
                .build()
            source = cts
            LocationServices.getFusedLocationProviderClient(app).getCurrentLocation(request, cts.token)
                .addOnSuccessListener { location ->
                    if (mine != generation) return@addOnSuccessListener
                    source = null
                    if (location != null && StarterAddPlace.validCoordinates(location.latitude, location.longitude)) onFix(location.latitude, location.longitude)
                    else onNone()
                }
                .addOnFailureListener {
                    if (mine != generation) return@addOnFailureListener
                    source = null
                    onNone()
                }
        } catch (e: SecurityException) {
            // the permission went away between the check and the request
            source = null
            return false
        }
        return true
    }

    /** Cancels a running fix; whatever it would still deliver is dropped. */
    fun cancel() {
        generation++
        source?.cancel()
        source = null
    }

    private companion object {
        const val MAX_AGE_MS = 60_000L
        const val DURATION_MS = 20_000L
    }
}

/** What the place step says about the current-location button; [text] is 0 when there is nothing to say. */
enum class PlaceFixStatus(@StringRes val text: Int) {
    IDLE(0), LOCATING(R.string.starter_place_locating), NO_FIX(R.string.starter_place_no_fix), LOCATION_OFF(R.string.starter_place_location_off);

    companion object {
        /** True unless the system location switch is off. */
        fun locationOn(context: Context): Boolean {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return true
            return LocationManagerCompat.isLocationEnabled(lm)
        }
    }
}
