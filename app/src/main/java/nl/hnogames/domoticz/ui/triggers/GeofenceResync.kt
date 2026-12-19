package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.containers.LocationInfo

/**
 * Registers the geofences again after a save only when what is registered changed. Registering makes Play Services fire ENTER again
 * for a zone the phone is inside, so a rename, a password change or a device link must not do it.
 * [read] gives the stored list (null: never saved). Call [before] ahead of the save and [after] behind it.
 */
class GeofenceResync(private val read: () -> List<LocationInfo>?, private val register: () -> Unit) {
    private data class Spot(val id: Int, val lat: Double?, val lng: Double?, val radius: Int)

    private var before: List<Spot>? = null

    fun before() {
        before = signature()
    }

    fun after() {
        val old = before
        before = null
        if (old == null || old != signature()) register()
    }

    /** What is registered: the enabled entries with id, centre and radius, in id order. A radius of 0 or less registers as the default. */
    private fun signature(): List<Spot> = read().orEmpty()
        .filter { it.enabled }
        .map { Spot(it.id, it.location?.latitude, it.location?.longitude, if (it.radius <= 0) TriggerRadius.DEFAULT else it.radius) }
        .sortedWith(compareBy({ it.id }, { it.lat }, { it.lng }, { it.radius }))
}
