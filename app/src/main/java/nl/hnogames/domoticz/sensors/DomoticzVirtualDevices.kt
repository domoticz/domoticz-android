package nl.hnogames.domoticz.sensors

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.volley.NetworkError
import com.android.volley.TimeoutError
import com.android.volley.VolleyError
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticzapi.Utils.AddressChangedException
import nl.hnogames.domoticzapi.Containers.ConfigInfo
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.HardwareInfo
import nl.hnogames.domoticzapi.Containers.LoginInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Interfaces.ConfigReceiver
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.HardwareReceiver
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver
import nl.hnogames.domoticzapi.Interfaces.NewIdxReceiver
import nl.hnogames.domoticzapi.Interfaces.ServerLocationReceiver
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import nl.hnogames.domoticzapi.Utils.DomoticzStatusException
import nl.hnogames.domoticzapi.Utils.PlainHttpRefusedException
import nl.hnogames.domoticzapi.Utils.RedirectedException
import nl.hnogames.domoticzapi.Utils.RequestRules
import nl.hnogames.domoticzapi.Utils.SessionUtil
import nl.hnogames.domoticzapi.Utils.SignInNeededException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * The requests through the server's pinned instance, shared with widgets and routines, so the app's active server is
 * never touched. Not for the main thread: each call waits for its answer.
 */
class DomoticzVirtualDevices(context: Context, private val server: ServerInfo) : VirtualDevices {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    override fun signInAwaited(): Boolean = SessionUtil(app).isSignInAwaited(server.serverName)

    override fun home(): Position? = ask { domoticz, answer ->
        domoticz.getConfigFresh(object : ConfigReceiver {
            override fun onReceiveConfig(settings: ConfigInfo?) =
                if (settings == null) answer.failed(null)
                else answer.done(HomeRule.position(settings.latitude, settings.longitude))

            override fun onError(error: Exception?) = answer.failed(error)
        })
    }

    override fun forecastHome(): Position? = ask { domoticz, answer ->
        domoticz.getForecastLocationFresh(object : ServerLocationReceiver {
            override fun onReceiveLocation(latitude: Double, longitude: Double) =
                answer.done(HomeRule.position(latitude, longitude))

            override fun onError(error: Exception?) = answer.failed(error)
        })
    }

    override fun hardware(): List<HardwareInfo> = ask { domoticz, answer ->
        domoticz.getHardwareFresh(object : HardwareReceiver {
            override fun onReceiveHardware(hardware: ArrayList<HardwareInfo>) = answer.done(hardware)
            override fun onError(error: Exception?) = answer.failed(error)
        })
    }

    override fun admin(): Boolean = ask { domoticz, answer ->
        domoticz.getUserRightsFresh(object : LoginReceiver {
            override fun OnReceive(info: LoginInfo?) = answer.done(info?.rights == ADMINISTRATOR)
            override fun onError(error: Exception?) = answer.failed(error)
        })
    }

    override fun devices(idx: List<Int>): List<ListedDevice> =
        list { domoticz, receiver -> domoticz.getOwnDevicesFresh(receiver, idx) }

    override fun allDevices(): List<ListedDevice> =
        list { domoticz, receiver -> domoticz.getAllDevicesFresh(receiver) }

    override fun addHardware(name: String): Int = ask { domoticz, answer ->
        domoticz.addVirtualHardware(name, newIdx(answer))
    }

    override fun createDevice(hardwareIdx: Int, name: String, type: SensorDeviceType): Int = ask { domoticz, answer ->
        domoticz.createVirtualDevice(hardwareIdx, name, type.mappedType, type.options, newIdx(answer))
    }

    override fun origin(): String? = ask { domoticz, answer -> answer.done(domoticz.currentOrigin()) }

    override fun update(idx: Int, value: SensorValue, origin: String?) = ask<Unit> { domoticz, answer ->
        val plainHttp = origin?.let { SafeAddress.guard(home = { HomeConnection.of(app, server, it) }) }
        domoticz.updateVirtualDevice(idx, value.nvalue, value.svalue, origin, plainHttp, done(answer))
    }

    override fun setIcon(idx: Int, name: String, icon: Int) = ask<Unit> { domoticz, answer ->
        domoticz.setVirtualDeviceIcon(idx, name, icon, done(answer))
    }

    override fun setUnused(idx: Int) = ask<Unit> { domoticz, answer ->
        domoticz.setVirtualDeviceUnused(idx, done(answer))
    }

    override fun completeDevices(idx: List<Int>): List<ListedDevice> =
        list { domoticz, receiver -> domoticz.getCompleteDevicesFresh(receiver, idx) }

    override fun deleteDevice(idx: Int) = ask<Unit> { domoticz, answer ->
        domoticz.deleteVirtualDevice(idx, done(answer))
    }

    override fun deleteHardware(idx: Int) = ask<Unit> { domoticz, answer ->
        domoticz.deleteVirtualHardware(idx, done(answer))
    }

    private fun done(answer: Answer<Unit>) = object : setCommandReceiver {
        override fun onReceiveResult(result: String?) = answer.done(Unit)
        override fun onError(error: Exception?) = answer.failed(error)
    }

    private fun newIdx(answer: Answer<Int>) = object : NewIdxReceiver {
        override fun onReceiveIdx(idx: Int) = answer.done(idx)
        override fun onError(error: Exception?) = answer.failed(error)
    }

    private fun list(request: (Domoticz, DevicesReceiver) -> Unit): List<ListedDevice> = ask { domoticz, answer ->
        request(domoticz, object : DevicesReceiver {
            override fun onReceiveDevices(devices: ArrayList<DevicesInfo>?) =
                answer.done(devices.orEmpty().map { ListedDevice.of(it) })

            override fun onReceiveDevice(device: DevicesInfo?) = answer.failed(null)

            override fun onError(error: Exception?) = answer.failed(error)
        })
    }

    /** The first answer counts, and none after the wait is over. */
    private class Answer<T> {
        private val result = AtomicReference<Result<T>?>()
        private val latch = CountDownLatch(1)

        fun done(value: T) = set(Result.success(value))

        fun failed(error: Exception?) = set(Result.failure(DeviceException(failureOf(error))))

        private fun set(value: Result<T>) {
            if (result.compareAndSet(null, value)) latch.countDown()
        }

        fun await(): T {
            try {
                latch.await(CALL_MS, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            result.compareAndSet(null, Result.failure(DeviceException(DeviceFailure.NO_CONNECTION)))
            return result.get()!!.getOrThrow()
        }
    }

    private fun <T> ask(request: (Domoticz, Answer<T>) -> Unit): T {
        val answer = Answer<T>()
        main.post {
            try {
                // the instance registers connectivity listeners, so it is made here
                request(WidgetDomoticz.forServer(app, server), answer)
            } catch (e: Exception) {
                answer.failed(e)
            }
        }
        return answer.await()
    }

    companion object {
        /**
         * Longer than a request can take which has to log in first: it, its retry with basic authentication, the login
         * and its retry, and both again. A shorter wait would call a refused password a lost connection.
         */
        internal const val CALL_MS = 45_000L
        private const val ADMINISTRATOR = 2

        fun failureOf(error: Throwable?): DeviceFailure {
            val status = (error as? VolleyError)?.networkResponse?.statusCode
            return when {
                error is SignInNeededException -> DeviceFailure.SIGN_IN
                error is AddressChangedException -> DeviceFailure.ADDRESS_CHANGED
                // refused at the moment of connecting: skipped and still due, as when the address changed
                error is PlainHttpRefusedException || error?.cause is PlainHttpRefusedException ->
                    DeviceFailure.ADDRESS_CHANGED
                error is RedirectedException -> DeviceFailure.REDIRECTED
                status == 403 -> DeviceFailure.FORBIDDEN
                // also a 401 which Android reports as a network error
                status == 401 || RequestRules.isSessionRefused(error) -> DeviceFailure.SIGN_IN
                status == 400 || error is DomoticzStatusException -> DeviceFailure.REJECTED
                // a server or proxy which is restarting: try again in the next run, without the pause
                error is NetworkError || error is TimeoutError -> DeviceFailure.NO_CONNECTION
                status != null && status >= 500 -> DeviceFailure.SERVER_ERROR
                else -> DeviceFailure.FAILED
            }
        }
    }
}
