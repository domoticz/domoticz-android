package nl.hnogames.domoticz.sensors.source

import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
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
        assertEquals(
            listOf(
                SleepPhase.OTHER, SleepPhase.AWAKE, SleepPhase.OTHER, SleepPhase.AWAKE, SleepPhase.LIGHT,
                SleepPhase.DEEP, SleepPhase.REM, SleepPhase.AWAKE,
            ),
            session.stages.map { it.phase },
        )
    }
}
