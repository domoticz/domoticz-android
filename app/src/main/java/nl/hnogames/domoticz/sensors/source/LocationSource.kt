package nl.hnogames.domoticz.sensors.source

import nl.hnogames.domoticz.sensors.LocationRule

/** A position as the phone gives it. Not a data class: it must not end up in a toString. */
class Fix(
    val latitude: Double,
    val longitude: Double,
    /** In metres; null when the phone does not say. */
    val accuracy: Float?,
    /** When it was taken, in milliseconds of the clock which runs since the phone started. */
    val at: Long,
)

/** Where the phone is; null when it cannot tell. */
interface LocationSource {
    fun fix(): Fix? = null
}

/** What the location service of the phone gives. Both block, and give null when there is nothing. */
interface FusedLocation {
    /** The position which the phone had last, of any age. */
    fun last(): Fix?

    /** Asks for a position now. */
    fun current(): Fix?
}

/**
 * One position for a whole run, asked for when the first sensor wants it: the last known one when it passes
 * [LocationRule], else one which is asked for now.
 */
class RunLocation(
    private val fused: FusedLocation,
    private val elapsed: () -> Long,
    private val found: (Fix) -> Unit = {},
) : LocationSource {
    private val snapshot by lazy { (usable(fused::last) ?: usable(fused::current))?.also(found) }

    override fun fix(): Fix? = snapshot

    private fun usable(ask: () -> Fix?): Fix? = try {
        ask()?.takeIf { LocationRule.usable(it, elapsed()) }
    } catch (e: RuntimeException) {
        // some phones refuse the location service
        null
    }
}

/** The position of the last run in this process, for the pages: they never ask the phone for one. */
object LastRunLocation : LocationSource {
    @Volatile
    private var last: Fix? = null

    fun keep(fix: Fix) {
        last = fix
    }

    fun clear() {
        last = null
    }

    override fun fix(): Fix? = last
}
