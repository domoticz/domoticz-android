package nl.hnogames.domoticz.sensors.source

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.Record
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
import nl.hnogames.domoticz.sensors.HealthRecord
import nl.hnogames.domoticz.sensors.SleepPhase
import nl.hnogames.domoticz.sensors.SleepSession
import nl.hnogames.domoticz.sensors.SleepStage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.time.Instant
import kotlin.reflect.KClass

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

    /**
     * Health Connect may estimate a total, of calories for one, where no app wrote anything: that names no origin,
     * and is no data.
     */
    internal fun total(kind: HealthKind, result: AggregationResult, metric: AggregateMetric<Any>): Double? =
        if (result.dataOrigins.isEmpty()) null else number(kind, result[metric])

    internal fun session(record: SleepSessionRecord) = SleepSession(
        record.startTime, record.endTime,
        record.stages.map { SleepStage(phase(it.stage), it.startTime, it.endTime) },
        record.metadata.dataOrigin.packageName, record.startZoneOffset, record.endZoneOffset,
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

    private val RECORDS: Map<HealthKind, KClass<out Record>> = mapOf(
        HealthKind.WEIGHT to WeightRecord::class,
        HealthKind.LEAN_MASS to LeanBodyMassRecord::class,
        HealthKind.BONE_MASS to BoneMassRecord::class,
        HealthKind.BODY_WATER to BodyWaterMassRecord::class,
        HealthKind.HEIGHT to HeightRecord::class,
        HealthKind.BASAL_METABOLIC_RATE to BasalMetabolicRateRecord::class,
        HealthKind.VO2_MAX to Vo2MaxRecord::class,
        HealthKind.BODY_FAT to BodyFatRecord::class,
        HealthKind.HEART_RATE to HeartRateRecord::class,
        HealthKind.RESTING_HEART_RATE to RestingHeartRateRecord::class,
        HealthKind.HEART_RATE_VARIABILITY to HeartRateVariabilityRmssdRecord::class,
        HealthKind.BREATHING_RATE to RespiratoryRateRecord::class,
        HealthKind.OXYGEN_SATURATION to OxygenSaturationRecord::class,
        HealthKind.BODY_TEMPERATURE to BodyTemperatureRecord::class,
        HealthKind.SYSTOLIC_PRESSURE to BloodPressureRecord::class,
        HealthKind.DIASTOLIC_PRESSURE to BloodPressureRecord::class,
        HealthKind.BLOOD_GLUCOSE to BloodGlucoseRecord::class,
    )

    /** The newest of each kind are enough; more than one, as a record of a wrong clock is skipped. */
    private const val PAGE = 10

    /** A record of the library in the unit of its sensor; of a heart rate series the newest sample. */
    internal fun record(record: Record): HealthRecord? = when (record) {
        is WeightRecord -> HealthRecord(record.time, record.weight.inKilograms)
        is LeanBodyMassRecord -> HealthRecord(record.time, record.mass.inKilograms)
        is BoneMassRecord -> HealthRecord(record.time, record.mass.inKilograms)
        is BodyWaterMassRecord -> HealthRecord(record.time, record.mass.inKilograms)
        is HeightRecord -> HealthRecord(record.time, record.height.inMeters * 100)
        is BasalMetabolicRateRecord -> HealthRecord(record.time, record.basalMetabolicRate.inKilocaloriesPerDay)
        is Vo2MaxRecord -> HealthRecord(record.time, record.vo2MillilitersPerMinuteKilogram)
        is BodyFatRecord -> HealthRecord(record.time, record.percentage.value)
        is HeartRateRecord ->
            record.samples.maxByOrNull { it.time }?.let { HealthRecord(it.time, it.beatsPerMinute.toDouble()) }
        is RestingHeartRateRecord -> HealthRecord(record.time, record.beatsPerMinute.toDouble())
        is HeartRateVariabilityRmssdRecord -> HealthRecord(record.time, record.heartRateVariabilityMillis)
        is RespiratoryRateRecord -> HealthRecord(record.time, record.rate)
        is OxygenSaturationRecord -> HealthRecord(record.time, record.percentage.value)
        is BodyTemperatureRecord -> HealthRecord(record.time, record.temperature.inCelsius)
        is BloodPressureRecord -> HealthRecord(
            record.time, record.systolic.inMillimetersOfMercury, record.diastolic.inMillimetersOfMercury,
        )
        is BloodGlucoseRecord -> HealthRecord(record.time, record.level.inMillimolesPerLiter)
        else -> null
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
                            total(kind, client.aggregate(request), metric)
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

        override fun records(
            kind: HealthKind, from: Instant, to: Instant, timeoutMs: Long,
        ): HealthAnswer<List<HealthRecord>> = healthAnswer {
            RECORDS[kind]?.let { type ->
                runBlocking { withTimeout(timeoutMs) { newest(type, from, to).mapNotNull(::record) } }
            }
        }

        private suspend fun <T : Record> newest(type: KClass<T>, from: Instant, to: Instant): List<T> =
            client.readRecords(
                ReadRecordsRequest(
                    type, TimeRangeFilter.between(from, to), ascendingOrder = false, pageSize = PAGE,
                ),
            ).records

        override fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> =
            PermissionController.createRequestPermissionResultContract()

        override fun settings(): Intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
    }
}
