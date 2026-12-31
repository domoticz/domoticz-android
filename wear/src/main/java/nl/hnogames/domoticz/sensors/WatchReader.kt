package nl.hnogames.domoticz.sensors

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper

/** Reads the watch once, for one question of the phone. Nothing keeps running after the answer. */
class WatchReader(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())

    /** [done] runs once, on the main thread. */
    fun read(done: (WatchAnswer) -> Unit) {
        main.post {
            val battery = try {
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            } catch (e: RuntimeException) {
                null
            }?.takeIf { it.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) }
            onWrist { done(WatchAnswer(battery?.let(::level), battery?.let(::charging), it)) }
        }
    }

    private fun level(battery: Intent): Int? {
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        return ((level * 100L + scale / 2) / scale).coerceAtMost(100).toInt()
    }

    private fun charging(battery: Intent): Boolean? = when (battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
        BatteryManager.BATTERY_STATUS_CHARGING -> true
        // full is also the state just after the watch is taken off the charger
        BatteryManager.BATTERY_STATUS_FULL ->
            battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1).takeIf { it >= 0 }?.let { it != 0 }
        BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
        else -> null
    }

    /** The first value of the off-body sensor; null without the sensor or without a value in time. */
    private fun onWrist(done: (Boolean?) -> Unit) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT)
        if (manager == null || sensor == null) return done(null)
        var waiting = true
        val listener = object : SensorEventListener {
            fun finish(value: Boolean?) {
                if (!waiting) return
                waiting = false
                manager.unregisterListener(this)
                done(value)
            }

            override fun onSensorChanged(event: SensorEvent) {
                finish(event.values.firstOrNull()?.let { it != 0f })
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        val registered = try {
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, main)
        } catch (e: RuntimeException) {
            false
        }
        if (registered) main.postDelayed({ listener.finish(null) }, WRIST_WAIT_MS)
        else listener.finish(null)
    }

    private companion object {
        /** Well within the time which the phone waits for the answer. */
        const val WRIST_WAIT_MS = 2_000L
    }
}
