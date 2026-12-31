package nl.hnogames.domoticz.sensors.source

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Volume
import nl.hnogames.domoticz.sensors.HealthKind
import nl.hnogames.domoticz.sensors.SleepPhase
import nl.hnogames.domoticz.sensors.SleepSession
import nl.hnogames.domoticz.sensors.SleepStage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.time.Instant

object HealthConnect {
    fun link(context: Context): HealthLink? = Client(context.applicationContext)

    private val TOTALS: Map<HealthKind, AggregateMetric<Any>> = mapOf(
        HealthKind.STEPS to StepsRecord.COUNT_TOTAL,
        HealthKind.DISTANCE to DistanceRecord.DISTANCE_TOTAL,
        HealthKind.FLOORS to FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL,
        HealthKind.ELEVATION to ElevationGainedRecord.ELEVATION_GAINED_TOTAL,
        HealthKind.TOTAL_CALORIES to TotalCaloriesBurnedRecord.ENERGY_TOTAL,
        HealthKind.ACTIVE_CALORIES to ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
        HealthKind.HYDRATION to HydrationRecord.VOLUME_TOTAL,
    )

    /** A total of the library in the unit of its sensor; null when there is no record. */
    internal fun number(kind: HealthKind, total: Any?): Double? = when (total) {
        is Long -> total.toDouble()
        is Double -> total
        is Length -> if (kind == HealthKind.DISTANCE) total.inKilometers else total.inMeters
        is Energy -> total.inKilocalories
        is Volume -> total.inLiters
        else -> null
    }

    internal fun session(record: SleepSessionRecord) = SleepSession(
        record.startTime, record.endTime,
        record.stages.map { SleepStage(phase(it.stage), it.startTime, it.endTime) },
    )

    private fun phase(stage: Int) = when (stage) {
        SleepSessionRecord.STAGE_TYPE_DEEP -> SleepPhase.DEEP
        SleepSessionRecord.STAGE_TYPE_LIGHT -> SleepPhase.LIGHT
        SleepSessionRecord.STAGE_TYPE_REM -> SleepPhase.REM
        SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
        SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
        -> SleepPhase.AWAKE
        else -> SleepPhase.OTHER
    }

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
            runBlocking { withTimeout(LinkHealth.CALL_MS) { client.permissionController.getGrantedPermissions() } }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } catch (e: Exception) {
            null
        } catch (e: LinkageError) {
            null
        }

        override fun total(kind: HealthKind, from: Instant, to: Instant, timeoutMs: Long): HealthAnswer<Double> =
            healthAnswer {
                TOTALS[kind]?.let { metric ->
                    runBlocking {
                        withTimeout(timeoutMs) {
                            val request = AggregateRequest(setOf(metric), TimeRangeFilter.between(from, to))
                            number(kind, client.aggregate(request)[metric])
                        }
                    }
                }
            }

        override fun sleep(from: Instant, to: Instant, timeoutMs: Long): HealthAnswer<List<SleepSession>> =
            healthAnswer {
                runBlocking {
                    withTimeout(timeoutMs) {
                        val request = ReadRecordsRequest(
                            SleepSessionRecord::class, TimeRangeFilter.between(from, to), ascendingOrder = false,
                        )
                        client.readRecords(request).records.map(::session)
                    }
                }
            }

        override fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> =
            PermissionController.createRequestPermissionResultContract()

        override fun settings(): Intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
    }
}
