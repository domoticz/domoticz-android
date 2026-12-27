package nl.hnogames.domoticz.sensors

import android.Manifest
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.work.Worker
import androidx.work.WorkerParameters
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.LocalNetwork
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.sensors.source.AndroidFusedLocation
import nl.hnogames.domoticz.sensors.source.HomeAnswer
import nl.hnogames.domoticz.sensors.source.AndroidAddresses
import nl.hnogames.domoticz.sensors.source.LastRunAddress
import nl.hnogames.domoticz.sensors.source.homeKey
import nl.hnogames.domoticz.sensors.source.RunAddress
import nl.hnogames.domoticz.sensors.source.LastRunLocation
import nl.hnogames.domoticz.sensors.source.RunHome
import nl.hnogames.domoticz.sensors.source.RunLocation
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil

/**
 * Runs [SensorRun] once. It always succeeds: the next periodic run is the retry, and after a lost connection also one
 * follow-up.
 */
class SensorWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        try {
            // never two runs at once, so that two never create at once
            GATE.run(
                force = inputData.getBoolean(SensorScheduler.KEY_FORCE, false),
                block = ::run,
                again = { SensorScheduler.runNow(applicationContext, it) },
            )
        } catch (e: Exception) {
            Log.e(TAG, "Sensor run failed: ${e.javaClass.simpleName}")
        }
        if (!isStopped && inputData.getBoolean(SensorScheduler.KEY_FASTER, false)) {
            SensorScheduler.nextFaster(applicationContext)
        }
        return Result.success()
    }

    private fun run() {
        val context = applicationContext
        val store = SensorStore.of(context)
        val state = store.state() ?: return
        if (!state.on) return
        Handler(Looper.getMainLooper()).post { AppController.refreshEntitlementIfOld() }
        val servers: List<ServerInfo> = ServerUtil(context).serverList.orEmpty()
        val target = state.server?.let { ServerMatch.find(servers, it.id, it.name) }
        if (target != null && localNetworkMissing(context, target)) {
            store.setResult(SensorResult.LOCAL_NETWORK, System.currentTimeMillis())
            return
        }
        // the server of the run itself, which can be another one when it was switched just now
        var server = target
        SensorRun(
            store = store,
            servers = servers,
            connect = { DomoticzVirtualDevices(context, it) },
            reader = SensorReader.of(
                context,
                RunLocation(AndroidFusedLocation(context), SystemClock::elapsedRealtime, LastRunLocation::keep),
                addresses = AndroidAddresses(context).let { RunAddress(it::line, LastRunAddress::keep, it::present) },
            ),
            home = { of, ask ->
                server = of
                home(context, of, ask)
            },
            defaultPhoneName = Build.MODEL.orEmpty(),
            paused = { EntitlementRepository.isPaused() },
            stopped = { isStopped },
            followUp = { SensorScheduler.runNow(context) },
            address = { origin ->
                SafeAddress.check(origin, home = { ip ->
                    server?.let { HomeConnection.of(context, it, ip).verdict } ?: HomeVerdict.NOT_SET
                })
            },
            onWifi = { onWifi(context) },
            phoneFacts = { phoneFacts(context, it) },
            // the follow-up asks for no other one, so that there is no chain
            retryLater = {
                if (!inputData.getBoolean(SensorScheduler.KEY_RETRY, false)) SensorScheduler.retryLater(context)
            },
        ).run(inputData.getBoolean(SensorScheduler.KEY_FORCE, false))
    }

    private fun home(context: Context, server: ServerInfo, ask: () -> Position?) = RunHome(
        server.homeKey,
        ask = ask,
        // without a location there nothing is known: newer servers never have it in this configuration
        cached = {
            server.getConfigInfo(context)?.let { HomeRule.position(it.latitude, it.longitude) }?.let(::HomeAnswer)
        },
        elapsed = SystemClock::elapsedRealtime,
    )

    private fun localNetworkMissing(context: Context, server: ServerInfo): Boolean {
        if (PermissionGate.isUsable(context, Feature.LOCAL_NETWORK)) return false
        // resolves host names, which the check after it then knows
        LocalNetwork.isLocalHostResolved(server.localServerUrl)
        LocalNetwork.isLocalHostResolved(server.remoteServerUrl)
        return LocalNetwork.usesLocalNetwork(server)
    }

    companion object {
        private const val TAG = "SensorWorker"
        private val GATE = RunGate()

        /** What the phone allows now, for a sensor with these needs. */
        fun phoneFacts(context: Context, needs: SensorNeeds): PhoneFacts {
            fun granted(permission: String) =
                ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
            val location = context.getSystemService(LocationManager::class.java)
            return PhoneFacts(
                permission = needs.feature?.let { PermissionGate.isUsable(context, it) } ?: true,
                precise = granted(Manifest.permission.ACCESS_FINE_LOCATION),
                background = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                    granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                locationOn = location != null && LocationManagerCompat.isLocationEnabled(location),
            )
        }

        /** For "Only on Wi-Fi": a cable counts too. */
        fun onWifi(context: Context): Boolean {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
            return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }

        /** Holds the runs back while [block] changes what they use. False when a run goes right now. */
        fun exclusive(context: Context, block: () -> Unit): Boolean {
            val app = context.applicationContext
            return GATE.exclusive(block) { SensorScheduler.runNow(app, it) }
        }
    }
}
