package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.ui.routines.KindMasterPrefs
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import com.google.android.gms.maps.model.LatLng
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.sensors.NamedPlace
import nl.hnogames.domoticz.ui.routines.StarterRadius
import nl.hnogames.domoticz.utils.GeoUtils
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** One beacon to monitor. The region is known by its name. */
data class BeaconRegistration(val region: String, val uuid: String, val major: Int, val minor: Int) {
    override fun toString() = "BeaconRegistration"
}

/** One place to watch, for entering and for leaving whichever of them is used. */
internal data class PlaceRegistration(val id: Int, val latitude: Double, val longitude: Double, val radius: Int) {
    override fun toString() = "PlaceRegistration"
}

/**
 * What routines have to register with the system: the starters that are on, of routines that are on. Null means the
 * routines cannot be read and what is registered must stay; an empty list would remove it.
 */
internal object RoutineRegistrations {
    private fun starters(list: RoutineList, kind: StarterKind): List<RoutineStarter>? {
        if (list is RoutineList.Unreadable) return null
        val ok = list as? RoutineList.Ok ?: return emptyList()
        if (ok.newer) return null
        return ok.entries.filterIsInstance<RoutineEntry.Ready>().map { it.routine }.filter { it.enabled }
            .flatMap { it.starters }.filter { it.enabled && it.kind == kind }
    }

    /** Nothing to register next to a routine that cannot be read says nothing about what that one needs. */
    private fun <T> known(list: RoutineList, found: List<T>): List<T>? = found.takeUnless {
        it.isEmpty() && (list as? RoutineList.Ok)?.entries?.any { e -> e is RoutineEntry.Blocked } == true
    }

    private fun text(t: RoutineStarter, key: String) =
        t.data?.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.ifEmpty { null }

    fun beacons(list: RoutineList): List<BeaconRegistration>? {
        val starters = starters(list, StarterKind.BEACON) ?: return null
        val found = starters.mapNotNull { beacon(it) }.distinct()
        return known(list, found)
    }

    /** What is registered for the beacon starter [t]; null when it cannot be. */
    fun beacon(t: RoutineStarter): BeaconRegistration? {
        val region = text(t, "region") ?: t.name?.ifEmpty { null } ?: return null
        val uuid = text(t, "uuid") ?: return null
        return BeaconRegistration(region, uuid, text(t, "major")?.toIntOrNull() ?: 0, text(t, "minor")?.toIntOrNull() ?: 0)
    }

    /** One per id, of several the last usable one: that is what the system would keep. */
    fun places(list: RoutineList): List<PlaceRegistration>? {
        val starters = starters(list, StarterKind.GEOFENCE) ?: return null
        val byId = LinkedHashMap<Int, PlaceRegistration>()
        for (t in starters) {
            val id = t.source.toIntOrNull() ?: continue
            val latitude = text(t, "latitude")?.toDoubleOrNull() ?: continue
            val longitude = text(t, "longitude")?.toDoubleOrNull() ?: continue
            byId[id] = PlaceRegistration(id, latitude, longitude, text(t, "radius")?.toDoubleOrNull()?.toInt() ?: 0)
        }
        return known(list, byId.values.toList())
    }

    /** The [places] which have a name, with it. A place without a radius has the usual one. */
    fun namedPlaces(list: RoutineList): List<NamedPlace>? {
        val places = places(list) ?: return null
        val starters = starters(list, StarterKind.GEOFENCE).orEmpty()
        return places.mapNotNull { place ->
            val name = starters.lastOrNull { it.source.toIntOrNull() == place.id && !it.name.isNullOrBlank() }?.name
                ?: return@mapNotNull null
            val radius = place.radius.takeIf { it > 0 } ?: StarterRadius.DEFAULT
            NamedPlace(name, place.latitude, place.longitude, radius)
        }
    }

    /** [places] as the entries [LocationInfo.toGeofence] builds from. */
    fun placeEntries(list: RoutineList): List<LocationInfo>? = places(list)?.map {
        LocationInfo(it.id, "", LatLng(it.latitude, it.longitude), it.radius).apply { enabled = true }
    }

    /**
     * Registers the places of the routines, reading nothing else of the routines. [done] is told true once Play Services
     * has taken them, or when there is nothing to do as places are switched off. It may be called later, on the main
     * thread.
     */
    fun register(context: Context, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        val places = placeEntries(RoutineStore.unconverted(app).list()) ?: return done(false)
        if (!KindMasterPrefs.isActive(app, StarterKind.GEOFENCE)) return done(true)
        // without the permission it waits for a later try
        if (!PermissionGate.isUsable(app, Feature.GEOFENCE) ||
            ActivityCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) return done(false)
        val fences = places.mapNotNull { it.toGeofence() }
        GeoUtils(app, null).ReplaceGeofences(fences) { done(it) }
    }
}
