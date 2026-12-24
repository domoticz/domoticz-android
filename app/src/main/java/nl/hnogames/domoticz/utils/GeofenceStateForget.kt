package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.ui.triggers.TriggerRadius

/** Which remembered geofence states stop being true after a save of the place list. Pure. */
object GeofenceStateForget {
    /** What a remembered state depends on. A radius of 0 or less registers as the default. */
    data class Spot(val id: Int, val lat: Double?, val lng: Double?, val radius: Int, val enabled: Boolean)

    /**
     * Ids to forget: gone from [after], moved, resized, or switched on or off (a disabled place ignores transitions, so its state
     * goes stale). A rename or a device link keeps the state. A re-id is a gone id; the new id was never remembered.
     */
    @JvmStatic
    fun ids(before: List<Spot>, after: List<Spot>): Set<Int> {
        val now = after.associateBy { it.id }
        return before.filter { now[it.id] != it }.map { it.id }.toSet()
    }

    @JvmStatic
    fun spots(list: List<LocationInfo>?): List<Spot> = list.orEmpty().map {
        Spot(it.id, it.location?.latitude, it.location?.longitude, if (it.radius <= 0) TriggerRadius.DEFAULT else it.radius, it.enabled)
    }

    /** Call with the places before and after a change; a null [after] forgets all of [before]. */
    @JvmStatic
    fun forget(store: GeofenceStateStore, before: List<LocationInfo>?, after: List<LocationInfo>?) {
        store.forget(ids(spots(before), spots(after)))
    }
}
