package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.speech.SpeechClaimKey
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import nl.hnogames.domoticz.triggers.TriggerRunId
import nl.hnogames.domoticz.triggers.routine.MigrationInput
import nl.hnogames.domoticz.triggers.routine.MigrationResult
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.servers
import nl.hnogames.domoticz.triggers.routine.RoutineJson
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineMigration
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** What each firing point hands the dispatcher must be the source the converted routine is stored under. */
class FiringKeyTest {
    private fun list(fields: String) = """[{$fields,"name":"A","switchIdx":1,"enabled":true}]"""

    @Test
    fun everyFiringPointUsesTheStoredSource() {
        val normalize = SpeechMatcher("", "", Locale.ENGLISH)::normalize
        val lists = mapOf(
            TriggerKind.NFC to list(""""id":"04A1B2""""),
            TriggerKind.QR to list(""""id":"Door Code""""),
            TriggerKind.WIFI to list(""""ssid":"Home Net""""),
            TriggerKind.BLUETOOTH to list(""""id":"aa:BB:cc:00:11:22""""),
            TriggerKind.BEACON to list(""""id":"E2C56DB5","major":1,"minor":2"""),
            TriggerKind.GEOFENCE to list(""""id":7,"latLng":{"latitude":1.0,"longitude":2.0},"radius":100"""),
            TriggerKind.SPEECH to list(""""id":"Turn  on Lamp!""""),
        )
        // what NFCServiceActivity, MainActivity, the receivers, AppController, the geofence service and SpeechViewModel pass
        val fired = mapOf(
            TriggerKind.NFC to "04A1B2",
            TriggerKind.QR to "Door Code",
            TriggerKind.WIFI to "Home Net",
            TriggerKind.BLUETOOTH to "aa:BB:cc:00:11:22",
            TriggerKind.BEACON to TriggerRunId.beacon("E2C56DB5", 1, 2),
            TriggerKind.GEOFENCE to 7.toString(),
            TriggerKind.SPEECH to SpeechClaimKey.of("Turn  on Lamp!", normalize) { emptySet() },
        )

        val input = MigrationInput(
            lists, activeServer = TriggerMigration.Server("s1", "Home"), normalize = normalize, serverList = servers(),
        )
        val written = (RoutineMigration.migrate(input) as MigrationResult.Done).values[RoutineStore.KEY]
        val stored = (RoutineJson.read(written) as RoutineList.Ok).entries
            .flatMap { (it as RoutineEntry.Ready).routine.triggers }.associate { it.kind to it.source }

        assertEquals(TriggerKind.values().toSet(), fired.keys)
        assertEquals(fired, stored)
        assertEquals("turn on lamp", stored[TriggerKind.SPEECH])
    }
}
