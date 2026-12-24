package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.speech.SpeechPhraseKey
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.TriggerMigration
import nl.hnogames.domoticz.routines.StarterRunId
import nl.hnogames.domoticz.routines.engine.MigrationInput
import nl.hnogames.domoticz.routines.engine.MigrationResult
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineFixtures.servers
import nl.hnogames.domoticz.routines.engine.RoutineJson
import nl.hnogames.domoticz.routines.engine.RoutineList
import nl.hnogames.domoticz.routines.engine.RoutineMigration
import nl.hnogames.domoticz.routines.engine.RoutineStore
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
            StarterKind.NFC to list(""""id":"04A1B2""""),
            StarterKind.QR to list(""""id":"Door Code""""),
            StarterKind.WIFI to list(""""ssid":"Home Net""""),
            StarterKind.BLUETOOTH to list(""""id":"aa:BB:cc:00:11:22""""),
            StarterKind.BEACON to list(""""id":"E2C56DB5","major":1,"minor":2"""),
            StarterKind.GEOFENCE to list(""""id":7,"latLng":{"latitude":1.0,"longitude":2.0},"radius":100"""),
            StarterKind.SPEECH to list(""""id":"Turn  on Lamp!""""),
        )
        // what NFCServiceActivity, MainActivity, the receivers, AppController, the geofence service and SpeechViewModel pass
        val fired = mapOf(
            StarterKind.NFC to "04A1B2",
            StarterKind.QR to "Door Code",
            StarterKind.WIFI to "Home Net",
            StarterKind.BLUETOOTH to "aa:BB:cc:00:11:22",
            StarterKind.BEACON to StarterRunId.beacon("E2C56DB5", 1, 2),
            StarterKind.GEOFENCE to 7.toString(),
            StarterKind.SPEECH to SpeechPhraseKey.of("Turn  on Lamp!", normalize) { emptySet() },
        )

        val input = MigrationInput(
            lists, activeServer = TriggerMigration.Server("s1", "Home"), normalize = normalize, serverList = servers(),
        )
        val written = (RoutineMigration.migrate(input) as MigrationResult.Done).values[RoutineStore.KEY]
        val stored = (RoutineJson.read(written) as RoutineList.Ok).entries
            .flatMap { (it as RoutineEntry.Ready).routine.triggers }.associate { it.kind to it.source }

        assertEquals(StarterKind.values().toSet(), fired.keys)
        assertEquals(fired, stored)
        assertEquals("turn on lamp", stored[StarterKind.SPEECH])
    }
}
