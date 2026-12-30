package nl.hnogames.domoticz.service

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.Session
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.CarInfo
import androidx.car.app.hardware.info.EnergyLevel
import androidx.car.app.hardware.info.Mileage
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.sensors.PhoneEvent
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorEvent
import nl.hnogames.domoticz.sensors.SensorScheduler
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.source.CarFeed
import nl.hnogames.domoticz.sensors.source.CarMapping
import nl.hnogames.domoticz.sensors.source.CarPolling
import java.util.concurrent.Executor

/**
 * Reads the car for the car sensors while a car screen session lives, also while another app is in front of ours: once
 * when it starts and then every few minutes. All on the main thread. Never logs what the car told.
 */
class CarCollector(private val session: Session) : DefaultLifecycleObserver {
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executor { handler.post(it) }
    private var polling: CarPolling? = null

    private val tick = object : Runnable {
        override fun run() {
            if (polling?.ask() == true) handler.postDelayed(this, EVERY_MS)
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        val context = session.carContext
        polling = CarPolling(
            listOf(energy(context), mileage(context)),
            apiLevel = { context.carAppApiLevel },
            wanted = { wanted(context) },
            note = { note(context, it) },
            failed = { Log.w(TAG, "Car data failed: $it") },
        )
        // after the first screen is there
        handler.post(tick)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        handler.removeCallbacks(tick)
        polling?.end()
        polling = null
    }

    private fun info(context: CarContext): CarInfo = context.getCarService(CarHardwareManager::class.java).carInfo

    private fun energy(context: CarContext): CarFeed {
        var answer: (Map<PhoneSensor, Long>) -> Unit = {}
        val listener = OnCarDataAvailableListener<EnergyLevel> {
            answer(CarMapping.energy(it.fuelPercent, it.batteryPercent, it.rangeRemainingMeters, it.energyIsLow))
        }
        return CarFeed(
            setOf(
                PhoneSensor.CAR_FUEL_LEVEL, PhoneSensor.CAR_BATTERY_LEVEL, PhoneSensor.CAR_RANGE,
                PhoneSensor.CAR_LOW_ENERGY,
            ),
            add = {
                answer = it
                info(context).addEnergyLevelListener(executor, listener)
            },
            remove = { info(context).removeEnergyLevelListener(listener) },
        )
    }

    private fun mileage(context: CarContext): CarFeed {
        var answer: (Map<PhoneSensor, Long>) -> Unit = {}
        val listener = OnCarDataAvailableListener<Mileage> {
            answer(CarMapping.mileage(it.odometerInKilometers))
        }
        return CarFeed(
            setOf(PhoneSensor.CAR_ODOMETER),
            add = {
                answer = it
                info(context).addMileageListener(executor, listener)
            },
            remove = { info(context).removeMileageListener(listener) },
        )
    }

    private fun wanted(context: CarContext): Set<PhoneSensor> {
        val state = SensorStore.of(context).state()
        val paused = EntitlementRepository.isPaused()
        return CarMapping.wanted(
            sends = { SensorEvent.sends(state, it, paused) },
            usable = { PermissionGate.isUsable(context, it) },
        )
    }

    private fun note(context: CarContext, values: Map<PhoneSensor, Long>) {
        val now = System.currentTimeMillis()
        val app = context.applicationContext
        if (SensorStore.of(app).noteEvents(values.mapValues { PhoneEvent(it.value, now) })) SensorScheduler.runNow(app)
    }

    private companion object {
        const val TAG = "CarCollector"
        const val EVERY_MS = 5 * 60 * 1000L
    }
}
