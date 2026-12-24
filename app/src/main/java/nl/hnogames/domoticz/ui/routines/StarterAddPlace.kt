package nl.hnogames.domoticz.ui.routines

import com.google.android.gms.maps.model.LatLng
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.TriggerMigration
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The pure parts of adding a place (geofence) trigger: the check of coordinates, the place picker result, the radius slider,
 * the map bounds of a place, the "already added" check, the suggested name and the entry to store.
 *
 * The address of a picked place comes from outside and is untrusted: it is only used for the suggested name, through [StarterDisplayText].
 * It is never stored in [LocationInfo.address] (that field holds a geocoder address, not text).
 */
object StarterAddPlace {
    /** A place as it was picked: [address] is trimmed, or null when there is none. */
    data class Picked(val latitude: Double, val longitude: Double, val address: String?) {
        override fun toString(): String = "Picked"
    }

    /** The corners of a map area; [west] is greater than [east] when the area crosses the antimeridian. */
    data class Bounds(val south: Double, val west: Double, val north: Double, val east: Double) {
        override fun toString(): String = "Bounds"
    }

    const val SLIDER_MAX = 1000
    private const val MAP_LAT_LIMIT = 85.0
    private const val METRES_PER_DEGREE = 111_320.0
    private const val EARTH_RADIUS = 6_371_000.0
    private const val FALLBACK_NAME = "Place"

    fun validCoordinates(lat: Double, lng: Double): Boolean =
        lat.isFinite() && lng.isFinite() && abs(lat) <= 90.0 && abs(lng) <= 180.0

    /**
     * The place of a result of the place picker (Leku), or null when an extra is missing or the coordinates are not valid:
     * a missing extra must never become (0, 0).
     */
    fun fromLeku(hasLat: Boolean, lat: Double, hasLng: Boolean, lng: Double, address: String?): Picked? {
        if (!hasLat || !hasLng || !validCoordinates(lat, lng)) return null
        return Picked(lat, lng, address?.trim()?.takeIf { it.isNotEmpty() })
    }

    /** False for a key that was not set: null, blank, or the literal "null" a missing build variable leaves behind. */
    fun mapsKeyUsable(key: String?): Boolean = !key.isNullOrBlank() && key.trim() != "null"

    /** The slider position (0..[SLIDER_MAX]) of [metres]. */
    fun sliderPosition(metres: Int): Int = (RadiusScale.toPosition(metres) * SLIDER_MAX).roundToInt().coerceIn(0, SLIDER_MAX)

    /** The radius of slider [position] (clamped to 0..[SLIDER_MAX]). Never decreases as [position] grows. */
    fun metresAt(position: Int): Int = RadiusScale.toMetres(position.coerceIn(0, SLIDER_MAX).toDouble() / SLIDER_MAX)

    /** The slider position that shows [StarterRadius.DEFAULT]. */
    val defaultPosition: Int get() = sliderPosition(StarterRadius.DEFAULT)

    /** The map area around a place with [radius] metres: latitude clamped to +-85 (the map cannot show the poles), longitude wrapped to -180..180. */
    fun bounds(lat: Double, lng: Double, radius: Int): Bounds {
        val la = (if (lat.isFinite()) lat else 0.0).coerceIn(-MAP_LAT_LIMIT, MAP_LAT_LIMIT)
        val ln = if (lng.isFinite()) lng else 0.0
        val r = radius.coerceIn(StarterRadius.MIN, StarterRadius.MAX).toDouble()
        val dLat = r / METRES_PER_DEGREE
        val dLng = min(180.0, r / (METRES_PER_DEGREE * cos(Math.toRadians(la))))
        return Bounds(
            south = (la - dLat).coerceIn(-MAP_LAT_LIMIT, MAP_LAT_LIMIT),
            west = wrap(ln - dLng),
            north = (la + dLat).coerceIn(-MAP_LAT_LIMIT, MAP_LAT_LIMIT),
            east = wrap(ln + dLng),
        )
    }

    private fun wrap(lng: Double): Double = ((lng + 180.0) % 360.0 + 360.0) % 360.0 - 180.0

    /**
     * The name offered on the last step: the address (made safe to show and cut to [StarterNameSuggestion.MAX_PART]) or, without one,
     * [fallbackName] ("Place", from the string resources) and the short coordinates, joined with the linked device, and made different from [taken]. Empty when no place is set.
     */
    fun suggestion(s: AddStarterState, taken: List<String?>, fallbackName: String = FALLBACK_NAME): String {
        val lat = s.latitude
        val lng = s.longitude
        if (lat == null || lng == null) return ""
        val where = StarterDisplayText.of(s.capturedLabel, StarterNameSuggestion.MAX_PART)
            .ifEmpty { String.format(Locale.ROOT, "%s %.3f, %.3f", fallbackName, lat, lng) }
        return uniqueName(StarterNameSuggestion.suggest(StarterKind.GEOFENCE, where, null), taken)
    }

    /** [base], or [base] with " 2", " 3", ... when another place has it already. Blank stays blank. */
    fun uniqueName(base: String, taken: List<String?>): String {
        if (base.isBlank()) return base
        val used = taken.mapNotNull { it?.trim()?.lowercase() }.toSet()
        if (base.trim().lowercase() !in used) return base
        var n = 2
        while ("$base $n".lowercase() in used) n++
        return "$base $n"
    }

    /** The id of a new place: one more than the highest. */
    fun nextId(ids: Collection<Int>?, reserved: Collection<String> = emptyList()): Int =
        TriggerMigration.nextGeofenceId(ids.orEmpty() + reserved.mapNotNull { it.toIntOrNull() })

    /**
     * The entry for [s]. It is enabled only when [turnOn] is set and a device is linked. [password] is the device password from the
     * link chain (null or blank: none). The address is never set. [s] must hold a valid place (see [AddStarterFlow.canAdvance]).
     */
    fun entry(s: AddStarterState, id: Int): LocationInfo {
        val lat = requireNotNull(s.latitude) { "no place" }
        val lng = requireNotNull(s.longitude) { "no place" }
        require(validCoordinates(lat, lng)) { "bad place" }
        return LocationInfo(id, s.name.trim(), LatLng(lat, lng), s.radius.coerceIn(StarterRadius.MIN, StarterRadius.MAX))
    }

    /** The place capture step may only use the location of the phone (a fix) while it is in front (resumed). */
    fun fixMayRun(s: AddStarterState, resumed: Boolean): Boolean = resumed && s.kind == StarterKind.GEOFENCE && s.step == AddStep.CAPTURE
}
