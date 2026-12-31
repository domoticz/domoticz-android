package nl.hnogames.domoticz.ui.sensors

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.sensors.AddressVerdict
import nl.hnogames.domoticz.sensors.DomoticzVirtualDevices
import nl.hnogames.domoticz.sensors.HomeConnection
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SafeAddress
import nl.hnogames.domoticz.sensors.SensorEncoder
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.source.AndroidWatchLink
import nl.hnogames.domoticz.sensors.source.HealthAccess
import nl.hnogames.domoticz.sensors.source.HealthConnect
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.sensors.source.WatchChoice
import nl.hnogames.domoticz.sensors.source.WatchSearch
import nl.hnogames.domoticzapi.Containers.ServerInfo
import java.util.concurrent.Executors

/** Reads the sensors of the page away from the main thread and keeps the answers over a rotation. */
class SensorsViewModel(application: Application) : AndroidViewModel(application) {
    private val cache = ReadingCache(SystemClock::elapsedRealtime)
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val waiting = LinkedHashSet<PhoneSensor>()
    private val reading = HashSet<PhoneSensor>()
    private val changes = MutableLiveData<Unit>()
    private val start = Runnable { readWaiting() }

    private val searcher = Executors.newSingleThreadExecutor()
    private val search = MutableLiveData<WatchSearch>()
    private var searching = false

    private val healthAccess = MutableLiveData<HealthAccess?>()
    private var healthRound = 0

    /** What Health Connect allows; no value until [loadHealth] answered. */
    val health: LiveData<HealthAccess?> get() = healthAccess

    /** Asks Health Connect away from the main thread; does nothing in an app without it. */
    fun loadHealth() {
        val link = HealthConnect.link(getApplication()) ?: return
        val round = ++healthRound
        searcher.execute {
            val access = HealthAccess.of(link)
            main.post { if (round == healthRound) healthAccess.value = access }
        }
    }

    /** What was known does not hold any more. */
    fun expireHealth() {
        healthAccess.value = null
        loadHealth()
    }

    /** The watches which are connected; no value until [findWatches] was asked. */
    val watches: LiveData<WatchSearch> get() = search

    /** Looks for the watches away from the main thread; what was found before stays until the answer is there. */
    fun findWatches() {
        if (searching) return
        searching = true
        if (search.value !is WatchSearch.Found) search.value = WatchSearch.Looking
        searcher.execute {
            // each call to Play services has a time limit
            val found = AndroidWatchLink(getApplication()).search()
            main.post {
                searching = false
                if (found is WatchSearch.Found) keepChoice(found)
                search.value = found
            }
        }
    }

    /** With several watches the page stores the one in use, as a run does. */
    private fun keepChoice(found: WatchSearch.Found) {
        val memory = SensorStore.of(getApplication()).watchMemory
        val ids = found.watches.map { it.id }.toSet()
        val withApp = found.watches.filter { it.hasApp }.map { it.id }.toSet()
        WatchChoice.keeps(memory.chosen(), memory.lastUsed(), ids, withApp)?.let(memory::keep)
    }

    /** Told when readings arrived. */
    val read: LiveData<Unit> get() = changes

    fun seen(sensor: PhoneSensor): Seen? = cache.get(sensor)

    /** See [ReadingCache.openHealth]; the page tells this before it asks for values. */
    fun openHealth(sensors: Set<PhoneSensor>) = cache.openHealth(sensors)

    fun expire() {
        cache.expire()
        lookedUp = null
    }

    private var lookedUp: String? = null
    private var verdict: Pair<String, AddressVerdict>? = null

    /**
     * Whether private values may go to [server]; null until that was looked up. It is looked up once per [expire], and
     * [read] tells when the answer is there.
     */
    fun address(server: ServerInfo): AddressVerdict? {
        val key = server.serverUniqueId + "\n" + server.serverName
        if (lookedUp != key) {
            lookedUp = key
            executor.execute {
                val found = runCatching {
                    SafeAddress.check(
                        DomoticzVirtualDevices(getApplication(), server).origin(),
                        home = { HomeConnection.of(getApplication(), server, it).verdict },
                    )
                }.getOrDefault(AddressVerdict.UNKNOWN)
                main.post {
                    verdict = key to found
                    changes.value = Unit
                }
            }
        }
        return verdict?.takeIf { it.first == key }?.second
    }

    /** Asks the phone for those without a fresh answer; wishes which come close together are read at once. */
    fun want(sensors: List<PhoneSensor>) {
        val stale = cache.stale(sensors).filter { it !in reading }
        if (stale.isEmpty()) return
        val idle = waiting.isEmpty()
        waiting.addAll(stale)
        val delay = cache.delay(stale)
        if (idle || delay == 0L) {
            main.removeCallbacks(start)
            main.postDelayed(start, delay)
        }
    }

    private fun readWaiting() {
        val batch = waiting.toList()
        waiting.clear()
        reading.addAll(batch)
        val round = cache.round()
        executor.execute {
            val reader = SensorReader.of(getApplication())
            reader.prepare(batch)
            val values = batch.map { sensor -> sensor to reader.read(sensor)?.let { SensorEncoder.encode(sensor, it) } }
            main.post {
                values.forEach { (sensor, value) -> cache.put(sensor, value, round) }
                reading.removeAll(batch.toSet())
                changes.value = Unit
            }
        }
    }

    override fun onCleared() {
        main.removeCallbacks(start)
        executor.shutdown()
        searcher.shutdown()
    }
}
