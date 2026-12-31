package nl.hnogames.domoticz.sensors.source

import android.annotation.SuppressLint
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.BloodGlucose
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Power
import androidx.health.connect.client.units.Pressure
import androidx.health.connect.client.units.Temperature
import androidx.health.connect.client.units.Volume
import nl.hnogames.domoticz.sensors.HealthKind
import nl.hnogames.domoticz.sensors.SleepPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class HealthConnectTest {
    private fun number(kind: HealthKind, total: Any?) = HealthConnect.number(kind, total)

    @Test
    fun aTotalIsInTheUnitOfItsSensor() {
        assertEquals(1.5, number(HealthKind.DISTANCE, Length.meters(1500.0))!!, 1e-9)
        assertEquals(1500.0, number(HealthKind.ELEVATION, Length.meters(1500.0))!!, 1e-9)
        assertEquals(2.5, number(HealthKind.TOTAL_CALORIES, Energy.calories(2500.0))!!, 1e-9)
        assertEquals(0.25, number(HealthKind.HYDRATION, Volume.milliliters(250.0))!!, 1e-9)
        assertEquals(12.0, number(HealthKind.STEPS, 12L)!!, 0.0)
        assertEquals(2.5, number(HealthKind.FLOORS, 2.5)!!, 0.0)
        assertNull(number(HealthKind.STEPS, null))
    }

    @Test
    fun anEstimateWithoutAnyRecordIsNoData() {
        @Suppress("UNCHECKED_CAST")
        val metric = TotalCaloriesBurnedRecord.ENERGY_TOTAL as AggregateMetric<Any>
        @SuppressLint("RestrictedApi")
        fun total(vararg origins: String) = HealthConnect.total(
            HealthKind.TOTAL_CALORIES,
            AggregationResult(
                emptyMap(), mapOf(metric.metricKey to 1500.0), origins.map { DataOrigin(it) }.toSet(),
            ),
            metric,
        )
        assertNull(total())
        assertEquals(1500.0, total("app")!!, 1e-9)
    }

    @Test
    fun aRecordIsInTheUnitOfItsSensor() {
        val time = Instant.parse("2026-06-09T22:00:00Z")
        val data = Metadata.manualEntry()
        fun value(record: Record) = HealthConnect.record(record)!!.value
        assertEquals(80.5, value(WeightRecord(time, null, Mass.kilograms(80.5), data)), 1e-9)
        assertEquals(182.0, value(HeightRecord(time, null, Length.meters(1.82), data)), 1e-9)
        assertEquals(1700.0, value(BasalMetabolicRateRecord(time, null, Power.kilocaloriesPerDay(1700.0), data)), 1e-6)
        assertEquals(18.5, value(BodyFatRecord(time, null, Percentage(18.5), data)), 1e-9)
        assertEquals(36.6, value(BodyTemperatureRecord(time, null, data, Temperature.celsius(36.6))), 1e-9)
        val end = time.plusSeconds(600)
        val series = HeartRateRecord(
            time, null, end, null,
            listOf(HeartRateRecord.Sample(time.plusSeconds(300), 70), HeartRateRecord.Sample(time, 60)), data,
        )
        val newest = HealthConnect.record(series)!!
        assertEquals(time.plusSeconds(300) to 70.0, newest.at to newest.value)
    }

    @Test
    fun aMeasurementOfBloodHasItsUnits() {
        val time = Instant.parse("2026-06-09T22:00:00Z")
        val data = Metadata.manualEntry()
        val pressure = HealthConnect.record(
            BloodPressureRecord(time, null, data, Pressure.millimetersOfMercury(121.0), Pressure.millimetersOfMercury(79.0)),
        )!!
        assertEquals(121.0 to 79.0, pressure.value to pressure.diastolic)
        val glucose = BloodGlucoseRecord(time, null, data, BloodGlucose.millimolesPerLiter(5.4))
        assertEquals(5.4, HealthConnect.record(glucose)!!.value, 1e-9)
    }

    @Test
    fun theStagesOfTheLibraryBecomePhases() {
        val start = Instant.parse("2026-06-09T22:00:00Z")
        val types = listOf(
            SleepSessionRecord.STAGE_TYPE_UNKNOWN, SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_SLEEPING, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
            SleepSessionRecord.STAGE_TYPE_LIGHT, SleepSessionRecord.STAGE_TYPE_DEEP,
            SleepSessionRecord.STAGE_TYPE_REM, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
        )
        val stages = types.mapIndexed { i, type ->
            SleepSessionRecord.Stage(start.plusSeconds(60L * i), start.plusSeconds(60L * i + 60), type)
        }
        val end = start.plusSeconds(3600)
        val session = HealthConnect.session(
            SleepSessionRecord(
                startTime = start, startZoneOffset = null, endTime = end, endZoneOffset = null,
                metadata = Metadata.manualEntry(), stages = stages,
            ),
        )
        assertEquals(start to end, session.start to session.end)
        assertNull(session.startOffset)
        assertEquals(
            listOf(
                SleepPhase.OTHER, SleepPhase.AWAKE, SleepPhase.OTHER, SleepPhase.AWAKE, SleepPhase.LIGHT,
                SleepPhase.DEEP, SleepPhase.REM, SleepPhase.AWAKE,
            ),
            session.stages.map { it.phase },
        )
    }
}
