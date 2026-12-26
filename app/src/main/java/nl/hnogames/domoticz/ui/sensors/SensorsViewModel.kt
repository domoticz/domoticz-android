package nl.hnogames.domoticz.ui.sensors

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorEncoder
import nl.hnogames.domoticz.sensors.source.AndroidPhoneSource
import nl.hnogames.domoticz.sensors.source.SensorReader
import java.util.concurrent.Executors

/** Reads the sensors of the page away from the main thread and keeps the answers over a rotation. */
class SensorsViewModel(application: Application) : AndroidViewModel(application) {
    private val cache = ReadingCache(SystemClock::elapsedRealtime)
    private val source = AndroidPhoneSource(application)
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val waiting = LinkedHashSet<PhoneSensor>()
    private val reading = HashSet<PhoneSensor>()
    private val changes = MutableLiveData<Unit>()
    private val start = Runnable { readWaiting() }

    /** Told when readings arrived. */
    val read: LiveData<Unit> get() = changes

    fun seen(sensor: PhoneSensor): Seen? = cache.get(sensor)

    /** Asks the phone for those without a fresh answer; wishes which come close together are read at once. */
    fun want(sensors: List<PhoneSensor>) {
        val stale = cache.stale(sensors).filter { it !in reading }
        if (stale.isEmpty()) return
        val idle = waiting.isEmpty()
        waiting.addAll(stale)
        if (idle) main.postDelayed(start, COMBINE_MS)
    }

    private fun readWaiting() {
        val batch = waiting.toList()
        waiting.clear()
        reading.addAll(batch)
        executor.execute {
            val reader = SensorReader(source)
            val values = batch.map { sensor -> sensor to reader.read(sensor)?.let { SensorEncoder.encode(sensor, it) } }
            main.post {
                values.forEach { (sensor, value) -> cache.put(sensor, value) }
                reading.removeAll(batch.toSet())
                changes.value = Unit
            }
        }
    }

    override fun onCleared() {
        main.removeCallbacks(start)
        executor.shutdown()
    }

    private companion object {
        const val COMBINE_MS = 300L
    }
}
