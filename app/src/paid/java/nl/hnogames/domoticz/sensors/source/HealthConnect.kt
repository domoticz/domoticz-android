package nl.hnogames.domoticz.sensors.source

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.time.Instant

object HealthConnect {
    fun link(context: Context): HealthLink? = Client(context.applicationContext)

    /** For each call: two of them in a run stay far below its time. */
    private const val TIMEOUT_MS = 10_000L

    private class Client(private val context: Context) : HealthLink {
        private val client by lazy { HealthConnectClient.getOrCreate(context) }

        override fun availability(): HealthAvailability = try {
            when (HealthConnectClient.getSdkStatus(context)) {
                HealthConnectClient.SDK_AVAILABLE -> HealthAvailability.AVAILABLE
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthAvailability.INSTALL
                else -> HealthAvailability.UNSUPPORTED
            }
        } catch (e: RuntimeException) {
            HealthAvailability.UNSUPPORTED
        } catch (e: LinkageError) {
            HealthAvailability.UNSUPPORTED
        }

        override fun backgroundAvailable(): Boolean = try {
            client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
                HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        } catch (e: RuntimeException) {
            false
        } catch (e: LinkageError) {
            false
        }

        override fun granted(): Set<String>? = try {
            runBlocking { withTimeout(TIMEOUT_MS) { client.permissionController.getGrantedPermissions() } }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } catch (e: Exception) {
            null
        } catch (e: LinkageError) {
            null
        }

        override fun steps(from: Instant, to: Instant): HealthCount = healthCount {
            runBlocking {
                withTimeout(TIMEOUT_MS) {
                    val request = AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(from, to))
                    client.aggregate(request)[StepsRecord.COUNT_TOTAL]
                }
            }
        }

        override fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> =
            PermissionController.createRequestPermissionResultContract()

        override fun settings(): Intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
    }
}
