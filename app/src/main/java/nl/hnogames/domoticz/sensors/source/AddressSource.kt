package nl.hnogames.domoticz.sensors.source

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The address of a position, as the first line of it; null when it is not known. */
interface AddressSource {
    fun address(fix: Fix): String? = null

    /** How the look-up of this run went, or null when there was none. */
    fun outcome(): AddressLookup? = null
}

/** [MISSING] is a phone which has nothing to look addresses up with. */
enum class AddressLookup { FOUND, FAILED, MISSING }

/** Looks the address up once in a run, which has one position. A failure or an empty answer is no address. */
class RunAddress(
    private val lookUp: (Fix) -> String?,
    private val found: (String) -> Unit = {},
    private val present: () -> Boolean = { true },
) : AddressSource {
    private var asked = false
    private var line: String? = null

    override fun address(fix: Fix): String? {
        if (!asked) {
            asked = true
            line = try {
                lookUp(fix)?.takeIf { it.isNotBlank() }?.also(found)
            } catch (e: Exception) {
                // the message could quote the position
                null
            }
        }
        return line
    }

    override fun outcome(): AddressLookup? = when {
        !asked -> null
        line != null -> AddressLookup.FOUND
        present() -> AddressLookup.FAILED
        else -> AddressLookup.MISSING
    }
}

/** The address of the last run in this process, for the pages: they never look one up. */
object LastRunAddress : AddressSource {
    @Volatile
    private var last: String? = null

    fun keep(line: String) {
        last = line
    }

    fun clear() {
        last = null
    }

    override fun address(fix: Fix): String? = last
}

/** What [block] gives within [millis]; null when it takes longer or fails. It blocks on a thread of its own. */
fun <T> within(millis: Long, block: () -> T?): T? {
    val executor = Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }
    return try {
        executor.submit<T?> { block() }.get(millis, TimeUnit.MILLISECONDS)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        null
    } catch (e: Exception) {
        null
    } finally {
        executor.shutdownNow()
    }
}
