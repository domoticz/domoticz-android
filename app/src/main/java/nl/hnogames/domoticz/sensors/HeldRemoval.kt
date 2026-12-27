package nl.hnogames.domoticz.sensors

/** [result] is null when a run held the removal back; [off] says that something was turned off and stays so. */
class Held(val result: RemovalResult?, val off: Boolean)

/**
 * Turns off first, then removes while no run goes. When a run keeps going, nothing was removed, and what was on is
 * turned on again.
 */
object HeldRemoval {
    private const val RETRY_MILLIS = 500L

    fun run(
        /** True when it was on. */
        turnOff: () -> Boolean,
        turnOn: () -> Unit,
        /** False, without running the block, while a run goes. */
        exclusive: (() -> Unit) -> Boolean,
        remove: () -> RemovalResult,
        clock: () -> Long,
        sleep: (Long) -> Unit,
        waitMillis: Long,
    ): Held {
        var wasOn = false
        var result: RemovalResult? = null
        try {
            wasOn = turnOff()
            var ran = false
            val until = clock() + waitMillis
            while (!ran && clock() < until) {
                ran = exclusive { result = remove() }
                if (!ran) sleep(RETRY_MILLIS)
            }
            if (!ran && wasOn) turnOn()
        } catch (e: Exception) {
            result = RemovalResult(0, 0, RemovalEnd.FAILED)
        }
        return Held(result, wasOn && result != null)
    }
}
