package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.servers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The seven lists as released versions stored them (the field names of their containers, no server), written out by
 * hand: nothing here comes from the code under test. They must stay readable now that nothing writes them any more.
 */
class OldStoredFormatTest {
    private fun entry(idField: String, id: String, idx: Int, more: String = "") =
        """[{$idField:$id,"name":"Entry $idx","switchIdx":$idx,"switchName":"Device $idx","switchPassword":"",""" +
            """"enabled":true,"isSceneOrGroup":false$more}]"""

    private val lists = mapOf(
        "nfc_tags" to entry("\"id\"", "\"04A1\"", 1),
        "qr_codes" to entry("\"id\"", "\"qr-1\"", 2, ""","value":"20""""),
        "wifi" to entry("\"ssid\"", "\"HomeNet\"", 3),
        "bluetooth" to entry("\"id\"", "\"00:11:22:33:44:55\"", 4),
        "beacon" to entry("\"id\"", "\"Hall\"", 5, ""","major":1,"minor":2"""),
        "geofence_locations" to entry("\"id\"", "7", 6, ""","latLng":{"latitude":52.0,"longitude":5.0},"radius":300,"address":{"mAddressLines":{"0":"Dam 1"},"mMaxAddressLineIndex":0}"""),
        "speech_commands" to entry("\"id\"", "\"lights\"", 8),
    )

    private val expected = mapOf(
        TriggerKind.NFC to (1 to "04A1"), TriggerKind.QR to (2 to "qr-1"), TriggerKind.WIFI to (3 to "HomeNet"),
        TriggerKind.BLUETOOTH to (4 to "00:11:22:33:44:55"), TriggerKind.BEACON to (5 to "Hall|1|2"),
        TriggerKind.GEOFENCE to (6 to "7"), TriggerKind.SPEECH to (8 to "lights"),
    )

    private fun check(written: String?) {
        val routines = (RoutineJson.read(written) as RoutineList.Ok).entries.map { (it as RoutineEntry.Ready).routine }
        assertEquals(expected.size, routines.size)
        for ((kind, wanted) in expected) {
            val routine = routines.single { r -> r.triggers.any { it.kind == kind } }
            assertEquals(kind.name, wanted.first, routine.actions.single().idx)
            assertEquals(kind.name, wanted.second, routine.triggers.first().source)
        }
    }

    @Test
    fun everyOldListIsConverted() {
        val input = MigrationInput(
            TriggerKind.values().associateWith { lists.getValue(it.prefKey) },
            activeServer = TriggerMigration.Server("s1", "Home"), normalize = { it.orEmpty() }, serverList = servers(),
        )
        check((RoutineMigration.migrate(input) as MigrationResult.Done).values[RoutineStore.KEY])
    }

    @Test
    fun anOlderExportIsImportedAsRoutines() {
        val file: Map<String, Any?> = lists + mapOf("remote_servers" to servers(), "enableNFC" to true)
        val plan = RoutineImport.plan(file, emptyMap(), true) { { it.orEmpty() } } as ImportPlan.Write
        check(plan.values[RoutineStore.KEY] as String)
        // the lists themselves are not brought back
        lists.keys.forEach { assertNull(it, plan.values[it]) }
    }
}
