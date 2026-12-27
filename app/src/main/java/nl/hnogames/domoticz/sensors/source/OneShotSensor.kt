package nl.hnogames.domoticz.sensors.source

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The first value of each listener sensor. All asked together share one wait of two seconds, and every listener is gone
 * when it ends. Android gives nothing to an app in the background for most of them: then there is no value.
 */
class OneShotSensor(context: Context) : MotionSource {
    private val context = context.applicationContext
    private val asked = HashSet<Motion>()
    private val values = ConcurrentHashMap<Motion, Float>()

    override fun value(motion: Motion): Float? {
        prepare(setOf(motion))
        return values[motion]
    }

    override fun prepare(motions: Set<Motion>) {
        val wanted = motions.filter { asked.add(it) }
        val manager = context.getSystemService(SensorManager::class.java) ?: return
        val present = wanted.mapNotNull { motion -> sensor(manager, motion)?.let { motion to it } }
        if (present.isEmpty()) return
        val latch = CountDownLatch(present.size)
        val listeners = ArrayList<SensorEventListener>()
        val thread = HandlerThread("one-shot-sensor")
        thread.start()
        try {
            val handler = Handler(thread.looper)
            for ((motion, sensor) in present) {
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val value = event.values.firstOrNull() ?: return
                        if (values.putIfAbsent(motion, value) == null) latch.countDown()
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                }
                listeners += listener
                if (!manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, handler)) {
                    latch.countDown()
                }
            }
            latch.await(WAIT_MS, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            listeners.forEach { manager.unregisterListener(it) }
            thread.quitSafely()
        }
    }

    private fun sensor(manager: SensorManager, motion: Motion): Sensor? = when (motion) {
        Motion.LIGHT -> manager.getDefaultSensor(Sensor.TYPE_LIGHT)
        Motion.PRESSURE -> manager.getDefaultSensor(Sensor.TYPE_PRESSURE)
        Motion.PROXIMITY -> manager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        Motion.HINGE ->
            if (Build.VERSION.SDK_INT >= 30) manager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) else null
        // without the permission there would only be the wait
        Motion.STEPS -> if (PermissionGate.isUsable(context, Feature.SENSOR_ACTIVITY)) {
            manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        } else {
            null
        }
    }

    private companion object {
        const val WAIT_MS = 2_000L
    }
}
