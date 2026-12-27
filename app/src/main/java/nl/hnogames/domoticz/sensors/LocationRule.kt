package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.Fix
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Which positions may be used, how one is written and when the phone has moved. */
object LocationRule {
    const val MAX_AGE_MS = 5 * 60 * 1000L
    const val MAX_ACCURACY_M = 200f

    /** Coordinates which moved less than this are not sent again. */
    const val MOVE_M = 100.0
    private const val EARTH_RADIUS_M = 6_371_008.8

    /** [elapsed] is the clock of [Fix.at]. A position which does not say how exact it is, is not used. */
    fun usable(fix: Fix, elapsed: Long): Boolean {
        val accuracy = fix.accuracy ?: return false
        return elapsed - fix.at in 0..MAX_AGE_MS && accuracy >= 0f && accuracy <= MAX_ACCURACY_M &&
            valid(fix.latitude, fix.longitude)
    }

    // 0,0 is what a broken source gives
    internal fun valid(latitude: Double, longitude: Double) =
        latitude in -90.0..90.0 && longitude in -180.0..180.0 && (latitude != 0.0 || longitude != 0.0)

    fun text(fix: Fix): String = String.format(Locale.ROOT, "%.5f, %.5f", fix.latitude, fix.longitude)

    /**
     * Whether two texts of [text] are [MOVE_M] or more apart, and no less than [accuracy], how exact the new one is in
     * metres: a smaller step can be the measuring alone. Also when one cannot be read.
     */
    fun moved(old: String, new: String, accuracy: Float = 0f): Boolean {
        val from = parse(old) ?: return true
        val to = parse(new) ?: return true
        return metres(from.first, from.second, to.first, to.second) >= maxOf(MOVE_M, accuracy.toDouble())
    }

    private fun parse(text: String): Pair<Double, Double>? {
        val latitude = text.substringBefore(',').trim().toDoubleOrNull() ?: return null
        val longitude = text.substringAfter(',', "").trim().toDoubleOrNull() ?: return null
        return latitude to longitude
    }

    /** Along the surface of a ball, which is close enough at these distances. */
    internal fun metres(latitude: Double, longitude: Double, toLatitude: Double, toLongitude: Double): Double {
        val north = sin(Math.toRadians(toLatitude - latitude) / 2)
        val east = sin(Math.toRadians(toLongitude - longitude) / 2)
        val half = north * north + cos(Math.toRadians(latitude)) * cos(Math.toRadians(toLatitude)) * east * east
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(half)))
    }
}
