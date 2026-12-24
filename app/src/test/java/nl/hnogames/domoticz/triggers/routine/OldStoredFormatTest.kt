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
    /** What differs between the variants, and has to come through. */
    private data class Fields(
        val password: String = "",
        val enabled: Boolean = true,
        val scene: Boolean = false,
        val value: String? = null,
    )

    private fun entry(idField: String, id: String, idx: Int, more: String = "", f: Fields = Fields()) =
        """[{$idField:$id,"name":"Entry $idx","switchIdx":$idx,"switchName":"Device $idx",""" +
            """"switchPassword":"${f.password}","enabled":${f.enabled},"isSceneOrGroup":${f.scene}""" +
            (f.value?.let { ""","value":"$it"""" } ?: "") + "$more}]"

    private fun lists(f: Fields = Fields(), address: Boolean = true) = mapOf(
        "nfc_tags" to entry("\"id\"", "\"04A1\"", 1, f = f),
        "qr_codes" to entry("\"id\"", "\"qr-1\"", 2, f = f),
        "wifi" to entry("\"ssid\"", "\"HomeNet\"", 3, f = f),
        "bluetooth" to entry("\"id\"", "\"00:11:22:33:44:55\"", 4, f = f),
        "beacon" to entry("\"id\"", "\"Hall\"", 5, ""","major":1,"minor":2""", f),
        "geofence_locations" to entry(
            "\"id\"", "7", 6,
            ""","latLng":{"latitude":52.0,"longitude":5.0},"radius":300""" +
                if (address) ""","address":{"mAddressLines":{"0":"Dam 1"},"mMaxAddressLineIndex":0}""" else "", f,
        ),
        "speech_commands" to entry("\"id\"", "\"lights\"", 8, f = f),
    )

    private val expected = mapOf(
        TriggerKind.NFC to (1 to "04A1"), TriggerKind.QR to (2 to "qr-1"), TriggerKind.WIFI to (3 to "HomeNet"),
        TriggerKind.BLUETOOTH to (4 to "00:11:22:33:44:55"), TriggerKind.BEACON to (5 to "Hall|1|2"),
        TriggerKind.GEOFENCE to (6 to "7"), TriggerKind.SPEECH to (8 to "lights"),
    )

    private fun routines(written: String?) =
        (RoutineJson.read(written) as RoutineList.Ok).entries.map { (it as RoutineEntry.Ready).routine }

    private fun check(written: String?, codes: String?, f: Fields, on: Boolean) {
        val routines = routines(written)
        assertEquals(expected.size, routines.size)
        for ((kind, wanted) in expected) {
            val routine = routines.single { r -> r.triggers.any { it.kind == kind } }
            assertEquals(kind.name, wanted.first, routine.actions.single().idx)
            assertEquals(kind.name, wanted.second, routine.triggers.first().source)
            val action = routine.actions.single()
            assertEquals(kind.name, "Entry ${wanted.first}", routine.name)
            assertEquals(kind.name, "Device ${wanted.first}", action.name)
            assertEquals(kind.name, f.value, action.levelName)
            assertEquals(kind.name, f.scene, action.isSceneOrGroup)
            assertEquals(kind.name, on && f.enabled, routine.enabled)
            val code = RoutineCodes.read(codes)?.get(routine.id)?.get(action.id)?.code
            assertEquals(kind.name, f.password.ifEmpty { null }, code)
        }
    }

    private fun migrate(lists: Map<String, String>, servers: String = servers()) = (RoutineMigration.migrate(
        MigrationInput(
            TriggerKind.values().filter { it.prefKey in lists }.associateWith { lists.getValue(it.prefKey) },
            activeServer = TriggerMigration.Server("s1", "Home"), normalize = { it.orEmpty() }, serverList = servers,
        )
    ) as MigrationResult.Done).values

    private fun converts(f: Fields, address: Boolean = true) {
        val values = migrate(lists(f, address))
        check(values[RoutineStore.KEY], values[RoutineStore.CODES_KEY], f, on = true)
    }

    @Test
    fun everyOldListIsConverted() = converts(Fields())

    @Test
    fun aPasscodeIsKeptApart() = converts(Fields(password = "4321"))

    @Test
    fun anEntryThatWasOffStaysOff() = converts(Fields(enabled = false))

    @Test
    fun aSceneOrGroupStaysOne() = converts(Fields(scene = true))

    @Test
    fun aSelectorLevelIsKeptByName() = converts(Fields(value = "Level 20"))

    @Test
    fun aPlaceWithoutAnAddressIsConverted() = converts(Fields(), address = false)

    /** The released app stored the name of a Bluetooth device as its id. */
    @Test
    fun aBluetoothDeviceKnownByItsNameIsConverted() {
        val list = """[{"id":"My car","name":"My car","switchIdx":4,"switchName":"Device 4","switchPassword":"",""" +
            """"enabled":true,"isSceneOrGroup":false}]"""
        val routine = routines(migrate(mapOf("bluetooth" to list))[RoutineStore.KEY]).single()
        assertEquals("My car", routine.name)
        assertEquals("My car", routine.triggers.first().name)
        assertEquals(true, routine.enabled)
        assertEquals(4, routine.actions.single().idx)
    }

    /** As an interim beta stored a list: every entry with its server. */
    @Test
    fun entriesOfSeveralServersKeepTheirOwn() {
        fun tag(id: String, idx: Int, server: String, name: String) =
            """{"id":"$id","name":"$id","switchIdx":$idx,"switchName":"Device $idx","switchPassword":"",""" +
                """"enabled":true,"isSceneOrGroup":false,"serverId":"$server","serverName":"$name"}"""

        val list = "[${tag("A", 1, "s1", "Home")},${tag("B", 2, "s2", "Cabin")}]"
        val both = servers(RoutineFixtures.server(), RoutineFixtures.server("cabin.example", "s2", "Cabin"))
        val byName = routines(migrate(mapOf("nfc_tags" to list), both)[RoutineStore.KEY]).associateBy { it.name }
        fun server(name: String) = byName.getValue(name).let { listOf(it.serverId, it.serverName, it.activeServer) }
        assertEquals(listOf("s1", "Home", false), server("A"))
        assertEquals(listOf("s2", "Cabin", false), server("B"))
    }

    @Test
    fun anOlderExportIsImportedAsRoutines() {
        val lists = lists()
        val file: Map<String, Any?> = lists + mapOf("remote_servers" to servers(), "enableNFC" to true)
        val plan = RoutineImport.plan(file, emptyMap()) { { it.orEmpty() } } as ImportPlan.Write
        // imported routines arrive switched off
        check(plan.values[RoutineStore.KEY] as String, plan.values[RoutineStore.CODES_KEY] as String?, Fields(), on = false)
        // the lists themselves are not brought back
        lists.keys.forEach { assertNull(it, plan.values[it]) }
    }
}
