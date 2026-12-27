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

    /**
     * Null for 0,0, which Domoticz gives when no location was set, for 1,1, which it gives when the stored one is
     * broken, and for what is not on the map.
     */
    fun position(latitude: Double, longitude: Double): Position? =
        Position(latitude, longitude).takeIf {
            LocationRule.valid(latitude, longitude) && !(latitude == 1.0 && longitude == 1.0)
        }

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
    /** How far past its radius a place is kept at least. */
    const val LEAVE_M = 50.0

    /**
     * A place of [before], which are those with the name which was told, while the phone is within its radius and a
     * margin, which is how exact the position is and at least [LEAVE_M], so that a position on the edge or in two places does not switch to and fro. A smaller place which the
     * phone is in takes over from it, and keeps it by the same margin. Else the smallest of the places within whose
     * radius the phone is, the nearest of equal ones; null when it is in none.
     */
    fun current(places: List<NamedPlace>, fix: Fix, before: List<NamedPlace> = emptyList()): NamedPlace? {
        fun metres(place: NamedPlace) =
            LocationRule.metres(fix.latitude, fix.longitude, place.latitude, place.longitude)
        val margin = maxOf(LEAVE_M, fix.accuracy?.toDouble() ?: 0.0)
        val order = compareBy<NamedPlace> { it.radius }.thenBy { metres(it) }
        val found = places.filter { metres(it) <= it.radius }.minWithOrNull(order)
        val kept = before.filter { metres(it) <= it.radius + margin }.minWithOrNull(order) ?: return found
        return found?.takeIf { it.radius < kept.radius } ?: kept
    }
}
