package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.Fix

/** A point on the map, such as home. Not a data class: it must not end up in a toString. */
class Position(val latitude: Double, val longitude: Double)

/** A saved place of the user's routines. No toString, as it says where the user goes. */
class NamedPlace(val name: String, val latitude: Double, val longitude: Double, val radius: Int)

/** How far the phone is from home and whether it is there. */
object HomeRule {
    const val HOME_M = 150.0
    const val AWAY_M = 250.0

    /** What decides between the two when nothing was told before. */
    const val FIRST_M = 200.0

    /** Null for 0,0, which Domoticz gives when no location was set, and for what is not on the map. */
    fun position(latitude: Double, longitude: Double): Position? =
        Position(latitude, longitude).takeIf { LocationRule.valid(latitude, longitude) }

    private fun metres(fix: Fix, home: Position) =
        LocationRule.metres(fix.latitude, fix.longitude, home.latitude, home.longitude)

    fun kilometres(fix: Fix, home: Position): Double = metres(fix, home) / 1000

    /**
     * On within [HOME_M], off when surely more than [AWAY_M] away. In between it is not sure, and only counts when
     * nothing was told before.
     */
    fun atHome(fix: Fix, home: Position): SensorReading.Flag {
        val distance = metres(fix, home)
        return when {
            distance <= HOME_M -> SensorReading.Flag(true)
            distance - (fix.accuracy ?: 0f) > AWAY_M -> SensorReading.Flag(false)
            else -> SensorReading.Flag(distance <= FIRST_M, unsure = true)
        }
    }
}

object PlaceRule {
    /** The nearest of the places within whose radius the phone is; null when it is in none. */
    fun current(places: List<NamedPlace>, fix: Fix): NamedPlace? = places
        .map { it to LocationRule.metres(fix.latitude, fix.longitude, it.latitude, it.longitude) }
        .filter { (place, distance) -> distance <= place.radius }
        .minByOrNull { it.second }
        ?.first
}
