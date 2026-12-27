package nl.hnogames.domoticz.sensors.source

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** The fused location of Play services. Not to be used on the main thread. */
class AndroidFusedLocation(context: Context) : FusedLocation {
    private val client by lazy { LocationServices.getFusedLocationProviderClient(context.applicationContext) }

    // the gate asks for the permission before a value is read
    @SuppressLint("MissingPermission")
    override fun last(): Fix? = await(client.lastLocation)

    @SuppressLint("MissingPermission")
    override fun current(): Fix? {
        val cancel = CancellationTokenSource()
        return try {
            await(client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancel.token))
        } finally {
            // one which took too long is stopped
            cancel.cancel()
        }
    }

    private fun await(task: Task<Location>): Fix? = try {
        Tasks.await(task, WAIT_SECONDS, TimeUnit.SECONDS)?.let {
            Fix(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy else null, it.elapsedRealtimeNanos / 1_000_000)
        }
    } catch (e: ExecutionException) {
        null
    } catch (e: TimeoutException) {
        null
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        null
    }

    private companion object {
        const val WAIT_SECONDS = 10L
    }
}
