package nl.hnogames.domoticz.ui.sensors

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.DeviceException
import nl.hnogames.domoticz.sensors.DeviceFailure
import nl.hnogames.domoticz.sensors.DomoticzVirtualDevices
import nl.hnogames.domoticz.sensors.HeldRemoval
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.RemovalEnd
import nl.hnogames.domoticz.sensors.RemovalPlan
import nl.hnogames.domoticz.sensors.RemovalResult
import nl.hnogames.domoticz.sensors.SensorRemoval
import nl.hnogames.domoticz.sensors.SensorScheduler
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.SensorWorker
import nl.hnogames.domoticzapi.Utils.ServerUtil
import kotlin.concurrent.thread

sealed class RemovalState {
    object Idle : RemovalState()
    object Working : RemovalState()
    class Ask(val plan: RemovalPlan, val server: String) : RemovalState()

    /** [result] is null when a run held the removal back; [off] says what was turned off and stays off. */
    class Done(val result: RemovalResult?, val off: Int? = null) : RemovalState()
}

/**
 * Removing goes on over a rotation. It runs here and not through WorkManager: a delete must never happen hours after it
 * was asked for.
 */
class RemovalViewModel(app: Application) : AndroidViewModel(app) {
    private val current = MutableLiveData<RemovalState>(RemovalState.Idle)
    val state: LiveData<RemovalState> get() = current

    private var only: PhoneSensor? = null
    private var asked: Pair<RemovalPlan, SensorRemoval>? = null

    /** Looks up what would be deleted. Changes nothing. */
    fun ask(sensor: PhoneSensor?) {
        if (current.value == RemovalState.Working) return
        only = sensor
        asked = null
        current.value = RemovalState.Working
        thread {
            var server = ""
            var failed: RemovalEnd? = null
            var plan: RemovalPlan? = null
            try {
                val context = getApplication<Application>()
                val servers = ServerUtil(context).serverList.orEmpty()
                val store = SensorStore.of(context)
                val target = SensorsModel.target(store.state()?.server, servers)
                if (target == null) {
                    failed = RemovalEnd.FAILED
                } else {
                    server = target.serverName.orEmpty()
                    val removal = SensorRemoval(store, DomoticzVirtualDevices(context, target), target, servers)
                    plan = removal.plan(sensor)
                    if (plan == null) failed = RemovalEnd.DOUBTFUL else asked = plan to removal
                }
            } catch (e: DeviceException) {
                failed = when (e.failure) {
                    DeviceFailure.FORBIDDEN -> RemovalEnd.NO_RIGHTS
                    DeviceFailure.SIGN_IN -> RemovalEnd.SIGN_IN
                    DeviceFailure.NO_CONNECTION, DeviceFailure.SERVER_ERROR -> RemovalEnd.NO_CONNECTION
                    else -> RemovalEnd.FAILED
                }
            } catch (e: Exception) {
                failed = RemovalEnd.FAILED
            }
            val end = failed
            current.postValue(
                if (end == null) RemovalState.Ask(plan!!, server)
                else RemovalState.Done(RemovalResult(0, 0, end)),
            )
        }
    }

    /** The user said yes: turns the sensors off, then deletes what was asked about. */
    fun confirm() {
        val (plan, removal) = asked ?: return
        asked = null
        val sensor = only
        val context = getApplication<Application>()
        current.value = RemovalState.Working
        thread {
            val store = SensorStore.of(context)
            fun turn(on: Boolean) {
                if (sensor == null) store.setOn(on) else store.setChoice(sensor, on)
                SensorScheduler.apply(context)
            }
            val held = HeldRemoval.run(
                turnOff = {
                    val state = store.state()
                    val was = if (sensor == null) state?.on else state?.chosen(sensor)
                    turn(false)
                    was == true
                },
                turnOn = { turn(true) },
                exclusive = { SensorWorker.exclusive(context, it) },
                remove = { removal.remove(plan, sensor) },
                clock = SystemClock::elapsedRealtime,
                sleep = Thread::sleep,
                waitMillis = WAIT_MILLIS,
            )
            val off = if (sensor == null) R.string.sensors_remove_off else R.string.sensors_remove_off_one
            current.postValue(RemovalState.Done(held.result, off.takeIf { held.off }))
        }
    }

    /** The answer was shown. */
    fun shown() {
        current.value = RemovalState.Idle
    }

    private companion object {
        /** As long as a request of a run which is going can take. */
        const val WAIT_MILLIS = 30_000L
    }
}
