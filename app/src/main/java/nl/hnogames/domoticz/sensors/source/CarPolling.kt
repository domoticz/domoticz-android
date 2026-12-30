package nl.hnogames.domoticz.sensors.source

import nl.hnogames.domoticz.sensors.PhoneSensor

/** One thing the car can be asked for, which answers with the values of [sensors]. */
class CarFeed(
    val sensors: Set<PhoneSensor>,
    /** Starts to listen; the car may answer more than once, also with nothing usable. */
    val add: (answer: (Map<PhoneSensor, Long>) -> Unit) -> Unit,
    val remove: () -> Unit,
)

/**
 * Asks the car for what is wanted and stops listening once it has answered. All on one thread. Nothing of the car may
 * stop the car screens, so what it throws ends here; [failed] is only told the kind of it.
 */
class CarPolling(
    private val feeds: List<CarFeed>,
    /** The car app API level which the host speaks. */
    private val apiLevel: () -> Int,
    private val wanted: () -> Set<PhoneSensor>,
    private val note: (Map<PhoneSensor, Long>) -> Unit,
    private val failed: (String) -> Unit = {},
) {
    private val listening = HashSet<CarFeed>()
    private var ended = false

    /** Asks anew. False when this car cannot be asked, or no longer. */
    fun ask(): Boolean {
        drop()
        if (ended) return false
        var can = true
        safely {
            val now = wanted()
            val asked = feeds.filter { feed -> feed.sensors.any { it in now } }
            if (asked.isEmpty()) return@safely
            if (apiLevel() < HARDWARE_API) {
                can = false
                return@safely
            }
            asked.forEach { feed ->
                // noted first: a listener can be kept by the library although starting it failed
                listening.add(feed)
                safely { feed.add { answered(feed, it) } }
            }
        }
        return can
    }

    /** Stops listening, for good. */
    fun end() {
        ended = true
        drop()
    }

    private fun answered(feed: CarFeed, values: Map<PhoneSensor, Long>) {
        // an answer can still be on its way when listening was stopped
        if (feed !in listening || values.isEmpty()) return
        stop(feed)
        safely {
            val now = wanted()
            val kept = values.filterKeys { it in now }
            if (kept.isNotEmpty()) note(kept)
        }
    }

    private fun drop() = listening.toList().forEach(::stop)

    private fun stop(feed: CarFeed) {
        listening.remove(feed)
        safely { feed.remove() }
    }

    private fun safely(block: () -> Unit) {
        try {
            block()
        } catch (e: RuntimeException) {
            // the host refuses, has no such part, or the permission was taken back
            failed(e.javaClass.simpleName)
        } catch (e: LinkageError) {
            failed(e.javaClass.simpleName)
        }
    }

    companion object {
        /** CarHardwareManager began with this car app API level. */
        const val HARDWARE_API = 3
    }
}
