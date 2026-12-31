package nl.hnogames.domoticz.sensors

import android.Manifest
import android.app.usage.UsageStatsManager
import android.os.PowerManager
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
import nl.hnogames.domoticz.sensors.source.AndroidWatchLink
import nl.hnogames.domoticz.sensors.source.AndroidAddresses
import nl.hnogames.domoticz.sensors.source.LastRunAddress
import nl.hnogames.domoticz.sensors.source.cachedHome
import nl.hnogames.domoticz.sensors.source.homeKey
import nl.hnogames.domoticz.sensors.source.RunAddress
import nl.hnogames.domoticz.sensors.source.LastRunLocation
import nl.hnogames.domoticz.sensors.source.LastRunWatch
import nl.hnogames.domoticz.sensors.source.HealthAccess
import nl.hnogames.domoticz.sensors.source.HealthConnect
import nl.hnogames.domoticz.sensors.source.LinkHealth
import nl.hnogames.domoticz.sensors.source.RunHome
import nl.hnogames.domoticz.sensors.source.RunLocation
import nl.hnogames.domoticz.sensors.source.RunWatch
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
        store.runStarted(EntitlementRepository.isPaused())
        Handler(Looper.getMainLooper()).post { AppController.refreshEntitlementIfOld() }
        // noted from here on, so that a run which fails or is killed while it gets ready shows too
        var end = { RunEnd(RunEnd.ERROR) }
        noted(context, noted@{ store.keepingBreak(System::currentTimeMillis, { isStopped }) {
            val servers: List<ServerInfo> = ServerUtil(context).serverList.orEmpty()
            val target = state.server?.let { ServerMatch.find(servers, it.id, it.name) }
            if (target != null && localNetworkMissing(context, target)) {
                end = { RunEnd(SensorResult.LOCAL_NETWORK.name) }
                store.setResult(SensorResult.LOCAL_NETWORK, System.currentTimeMillis())
                return@keepingBreak
            }
            // the server of the run itself, which can be another one when it was switched just now
            var server = target
            val healthLink = HealthConnect.link(context)
            // asked once for the run, not for every health sensor
            val healthAccess by lazy { HealthAccess.of(healthLink) }
            val run = SensorRun(
                store = store,
                servers = servers,
                connect = { DomoticzVirtualDevices(context, it) },
                reader = SensorReader.of(
                    context,
                    RunLocation(AndroidFusedLocation(context), SystemClock::elapsedRealtime, LastRunLocation::keep),
                    addresses = AndroidAddresses(context).let { RunAddress(it::line, LastRunAddress::keep, it::present) },
                    watch = RunWatch(AndroidWatchLink(context), store.watchMemory, LastRunWatch::keep),
                    health = LinkHealth(
                        healthLink, keep = { store.healthProblems(it) },
                        first = store::healthFirst, cut = { store.setHealthFirst(it) },
                    ),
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
                phoneFacts = { needs ->
                    needs.health?.let { healthAccess.facts(it) } ?: phoneFacts(context, needs)
                },
                // the follow-up asks for no other one, so that there is no chain
                retryLater = {
                    if (!inputData.getBoolean(SensorScheduler.KEY_RETRY, false)) SensorScheduler.retryLater(context)
                },
            )
            end = { RunEnd(run.outcome, run.due, run.sent, partHeld = run.partHeld) }
            run.run(inputData.getBoolean(SensorScheduler.KEY_FORCE, false))
        } }) { end() }
    }

    /** Runs [work] with a note in the journal before and after it. The note never keeps [work] from running. */
    private fun noted(context: Context, work: () -> Unit, end: () -> RunEnd) {
        val started = SystemClock.elapsedRealtime()
        var journal: RunJournal? = null
        var id = 0L
        try {
            val keys = inputData.keyValueMap
            val trigger = RunTrigger.of(
                inputData.getBoolean(SensorScheduler.KEY_FASTER, false),
                inputData.getBoolean(SensorScheduler.KEY_RETRY, false),
                inputData.getBoolean(SensorScheduler.KEY_SOON, false),
                keys[SensorScheduler.KEY_FORCE] as? Boolean,
            )
            journal = RunJournal.of(context)
            id = journal.start(System.currentTimeMillis(), trigger, EntitlementRepository.isPaused(), runPhone(context))
        } catch (e: Exception) {
            Log.e(TAG, "Journal failed: ${e.javaClass.simpleName}")
        }
        try {
            work()
        } finally {
            try {
                val stop = if (!isStopped) null else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) stopReason else -1
                journal?.end(id, end().copy(millis = SystemClock.elapsedRealtime() - started, stop = stop))
            } catch (e: Exception) {
                Log.e(TAG, "Journal failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun runPhone(context: Context): RunPhone {
        val power = context.getSystemService(PowerManager::class.java)
        val bucket = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            context.getSystemService(UsageStatsManager::class.java)?.appStandbyBucket
        } else {
            null
        }
        return RunPhone(
            bucket, power?.isDeviceIdleMode == true,
            power?.isIgnoringBatteryOptimizations(context.packageName) == true,
        )
    }

    private fun home(context: Context, server: ServerInfo, ask: () -> Position?) = RunHome(
        server.homeKey,
        ask = ask,
        cached = { server.getConfigInfo(context)?.let { cachedHome(it.latitude, it.longitude) } },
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
            // blocks: the pages ask Health Connect away from the main thread
            needs.health?.let { return HealthAccess.of(HealthConnect.link(context)).facts(it) }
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
