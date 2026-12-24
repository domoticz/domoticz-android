package nl.hnogames.domoticz.ui.triggers

import com.google.android.gms.maps.model.LatLng
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The pure parts of adding a place (geofence) trigger: the check of coordinates, the place picker result, the radius slider,
 * the map bounds of a place, the "already added" check, the suggested name and the entry to store.
 *
 * The address of a picked place comes from outside and is untrusted: it is only used for the suggested name, through [TriggerDisplayText].
 * It is never stored in [LocationInfo.address] (that field holds a geocoder address, not text).
 */
object TriggerAddPlace {
    /** A place as it was picked: [address] is trimmed, or null when there is none. */
    data class Picked(val latitude: Double, val longitude: Double, val address: String?)

    /** The corners of a map area; [west] is greater than [east] when the area crosses the antimeridian. */
    data class Bounds(val south: Double, val west: Double, val north: Double, val east: Double)

    const val SLIDER_MAX = 1000
    private const val SAME_SPOT_METRES = 10.0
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

    /** The slider position that shows [TriggerRadius.DEFAULT]. */
    val defaultPosition: Int get() = sliderPosition(TriggerRadius.DEFAULT)

    /** The map area around a place with [radius] metres: latitude clamped to +-85 (the map cannot show the poles), longitude wrapped to -180..180. */
    fun bounds(lat: Double, lng: Double, radius: Int): Bounds {
        val la = (if (lat.isFinite()) lat else 0.0).coerceIn(-MAP_LAT_LIMIT, MAP_LAT_LIMIT)
        val ln = if (lng.isFinite()) lng else 0.0
        val r = radius.coerceIn(TriggerRadius.MIN, TriggerRadius.MAX).toDouble()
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
     * The stored row with the same centre (within 10 m) and the same radius, or null. Only a helper: the caller decides whether
     * a duplicate is blocked or only warned about.
     */
    fun existing(rows: List<TriggerRow>, lat: Double, lng: Double, radius: Int): TriggerRow? {
        if (!validCoordinates(lat, lng)) return null
        return rows.lastOrNull { row ->
            val p = row.draft.latLng
            p != null && row.draft.radius == radius && metresBetween(p.latitude, p.longitude, lat, lng) <= SAME_SPOT_METRES
        }
    }

    private fun metresBetween(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * EARTH_RADIUS * asin(min(1.0, sqrt(a)))
    }

    /**
     * The name offered on the last step: the address (made safe to show and cut to [TriggerNameSuggestion.MAX_PART]) or, without one,
     * [fallbackName] ("Place", from the string resources) and the short coordinates, joined with the linked device, and made different from [taken]. Empty when no place is set.
     */
    fun suggestion(s: AddTriggerState, taken: List<String?>, fallbackName: String = FALLBACK_NAME): String {
        val lat = s.latitude
        val lng = s.longitude
        if (lat == null || lng == null) return ""
        val where = TriggerDisplayText.of(s.capturedLabel, TriggerNameSuggestion.MAX_PART)
            .ifEmpty { String.format(Locale.ROOT, "%s %.3f, %.3f", fallbackName, lat, lng) }
        return uniqueName(TriggerNameSuggestion.suggest(TriggerKind.GEOFENCE, where, null, s.deviceName), taken)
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
     * link chain (null or blank: none). The address is never set. [s] must hold a valid place (see [AddTriggerFlow.canAdvance]).
     */
    fun entry(s: AddTriggerState, id: Int, serverId: String?, serverName: String?, password: String?, turnOn: Boolean): LocationInfo {
        val lat = requireNotNull(s.latitude) { "no place" }
        val lng = requireNotNull(s.longitude) { "no place" }
        require(validCoordinates(lat, lng)) { "bad place" }
        return LocationInfo(id, s.name.trim(), LatLng(lat, lng), s.radius.coerceIn(TriggerRadius.MIN, TriggerRadius.MAX)).apply {
            switchIdx = if (s.hasDevice) s.deviceIdx else 0
            switchName = if (s.hasDevice) s.deviceName else null
            value = if (s.hasDevice) s.value else null
            isSceneOrGroup = s.hasDevice && s.isSceneOrGroup
            switchPassword = if (s.hasDevice) password.orEmpty() else ""
            enabled = turnOn && s.enabledOnSave
            this.serverId = serverId
            this.serverName = serverName
        }
    }

    /** The place capture step may only use the location of the phone (a fix) while it is in front (resumed). */
    fun fixMayRun(s: AddTriggerState, resumed: Boolean): Boolean = resumed && s.kind == TriggerKind.GEOFENCE && s.step == AddStep.CAPTURE
}
