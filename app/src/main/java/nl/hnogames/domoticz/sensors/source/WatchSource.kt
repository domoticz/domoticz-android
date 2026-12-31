package nl.hnogames.domoticz.sensors.source

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.WatchAnswer
import java.util.concurrent.TimeUnit

/** Why there is nothing from the watch. */
/** [PHONE_OLD] is an answer in a newer format, [NO_WRIST] one which does not say whether the watch is worn. */
enum class WatchStatus { NO_WATCH, NO_APP, NO_REPLY, PHONE_OLD, NO_WRIST, CHOSEN_AWAY }

/** What one run learned. [connected] is null when the phone could not tell. */
class WatchState(val connected: Boolean? = null, val status: WatchStatus? = null, val answer: WatchAnswer? = null) {
    override fun toString() = "WatchState"
}

interface WatchSource {
    fun prepare(sensors: Collection<PhoneSensor>) {}
    fun state(): WatchState? = null
}

/** The calls to Play services. Each one blocks, and gives null when it fails or takes too long. */
interface WatchLink {
    fun connected(): Set<String>?
    fun withApp(): Set<String>?
    fun ask(node: String): ByteArray?
}

/** What is kept of which watch is used. */
fun interface WatchMemory {
    /** The chosen watch, or null. */
    fun chosen(): String?

    /** The watch which was asked last. */
    fun lastUsed(): String? = null

    /** Makes [node] the chosen watch, if there is none. */
    fun keep(node: String) {}

    fun used(node: String) {}
}

/**
 * The watch of one run: the watches are looked for once, and one is asked once, both only when a sensor of the list
 * needs it. [WatchChoice.node] says which one; "connected" is about the [chosen] watch when there is one.
 */
class RunWatch(
    private val link: WatchLink,
    private val memory: WatchMemory = WatchMemory { null },
    private val keep: (WatchState) -> Unit,
) : WatchSource {
    private var state: WatchState? = null
    private var choice: String? = null
    private var nodes: Set<String> = emptySet()
    private var asked = false

    override fun prepare(sensors: Collection<PhoneSensor>) {
        val wanted = sensors.filter { it.watch }
        if (wanted.isEmpty()) return
        var now = state ?: look()
        if (!asked && now.connected == true && wanted.any { it != PhoneSensor.WATCH_CONNECTED }) {
            asked = true
            now = ask()
        }
        state = now
        if (memory.chosen() == choice) keep(now)
    }

    /** Nothing once another watch was chosen: what this run heard is of the one before. */
    override fun state(): WatchState? = state?.takeIf { memory.chosen() == choice }

    private fun look(): WatchState {
        choice = memory.chosen()
        // a failed look says nothing about whether there is a watch
        val found = link.connected() ?: return WatchState(status = WatchStatus.NO_REPLY)
        choose(found, emptySet())
        val mine = choice
        nodes = if (mine == null) found else found.filter { it == mine }.toSet()
        return when {
            found.isEmpty() -> WatchState(false, WatchStatus.NO_WATCH)
            nodes.isEmpty() -> WatchState(false, WatchStatus.CHOSEN_AWAY)
            else -> WatchState(true)
        }
    }

    private fun ask(): WatchState {
        val capable = link.withApp() ?: return WatchState(true, WatchStatus.NO_REPLY)
        choose(nodes, capable)
        val node = WatchChoice.node(choice, nodes, capable) ?: return WatchState(true, WatchStatus.NO_APP)
        memory.used(node)
        val reply = link.ask(node) ?: return WatchState(true, WatchStatus.NO_REPLY)
        val answer = WatchAnswer.decode(reply) ?: return WatchState(
            true, if (WatchAnswer.isNewer(reply)) WatchStatus.PHONE_OLD else WatchStatus.NO_APP,
        )
        return WatchState(true, WatchStatus.NO_WRIST.takeIf { answer.onWrist == null }, answer)
    }

    /** A choice which could not be stored leaves [choice] apart from the stored one: nothing is kept or sent then. */
    private fun choose(connected: Set<String>, capable: Set<String>) {
        WatchChoice.keeps(choice, memory.lastUsed(), connected, capable)?.let {
            memory.keep(it)
            choice = it
        }
    }
}

/** What the last run heard, for the pages: they never ask the watch. */
object LastRunWatch : WatchSource {
    @Volatile
    private var last: WatchState? = null

    fun keep(state: WatchState) {
        last = state
    }

    fun clear() {
        last = null
    }

    override fun state(): WatchState? = last
}

/** Not to be called on the main thread. */
class AndroidWatchLink(context: Context) : WatchLink {
    private val app = context.applicationContext

    override fun connected(): Set<String>? = nodes()?.map { it.id }?.toSet()

    private fun nodes() = await { Wearable.getNodeClient(app).connectedNodes }

    /** The connected watches for a page, with their names. */
    fun search(): WatchSearch {
        val nodes = nodes() ?: return WatchSearch.Failed
        val capable = if (nodes.isEmpty()) emptySet() else withApp() ?: return WatchSearch.Failed
        return WatchSearch.Found(nodes.map { FoundWatch(it.id, it.displayName, it.id in capable) })
    }

    override fun withApp(): Set<String>? = await {
        Wearable.getCapabilityClient(app).getCapability(WatchAnswer.CAPABILITY, CapabilityClient.FILTER_REACHABLE)
    }?.nodes?.map { it.id }?.toSet()

    override fun ask(node: String): ByteArray? = await {
        Wearable.getMessageClient(app).sendRequest(node, WatchAnswer.REQUEST_PATH, ByteArray(0))
    }

    private fun <T> await(task: () -> Task<T>): T? = try {
        Tasks.await(task(), WAIT_SECONDS, TimeUnit.SECONDS)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        null
    } catch (e: Exception) {
        // no Play services, no watch app on the phone, or no answer in time
        null
    }

    private companion object {
        const val WAIT_SECONDS = 5L
    }
}
