package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What an import may switch on: nothing that the device has not switched on and confirmed itself. */
class RoutineImportSafetyTest {
    private val plain = routine("r1").let { r -> r.copy(actions = r.actions.map { it.copy(id = "a1") }) }
    private val allowed = plain.copy(actions = plain.actions.map { it.copy(allowGuarded = true) })
    private val exact = plain.copy(
        actions = plain.actions.map { it.copy(command = RoutineCommand.FOLLOW_TRIGGER, exact = true) },
    )

    private fun list(vararg r: Routine) = RoutineJson.write(r.map { RoutineEntry.Ready(it) })

    private fun codes(vararg ids: String) = RoutineCodes.write(
        ids.associateWith { mapOf("a1" to RoutineCode(5, false, "s1", "Home", "1234")) },
    )

    private fun entries(raw: String?) = (RoutineJson.read(raw) as RoutineList.Ok).entries

    private fun imported(file: String, current: String?, fileCodes: String? = null, currentCodes: String? = null) =
        RoutineStore.importValues(
            listOfNotNull("routines" to file, fileCodes?.let { "routine_codes" to it }).toMap(), current, null, currentCodes,
        )

    private fun ready(values: Map<String, String>) = (entries(values["routines"]).single() as RoutineEntry.Ready).routine

    /** A routine a newer version wrote, with the same starter and device as [plain]. */
    private fun newer(id: String, enabled: Boolean = true) = json(allowed.copy(id = id, enabled = enabled))
        .apply { addProperty("schema", 3) }

    @Test
    fun anImportedGuardedOrExactRoutine_arrivesOffAndUnconfirmed() {
        for (routine in listOf(allowed, exact)) {
            val after = ready(imported(list(routine), null))
            assertFalse(after.enabled)
            assertTrue(after.actions.single().unconfirmed)
            assertEquals(RoutineMigration.NOTE_IMPORTED, after.note)
        }
        // without such an action an import is as it was
        assertEquals(list(plain), imported(list(plain), null)["routines"])
    }

    @Test
    fun theSameRoutineSwitchedOnHere_staysOnWithItsCode() {
        for (routine in listOf(allowed, exact)) {
            val values = imported(list(routine), list(routine), currentCodes = codes("r1"))
            assertEquals(routine, ready(values))
            assertFalse(RoutineStore.CODES_KEY in values && "1234" !in values.getValue(RoutineStore.CODES_KEY))
            // switched off here, so there is no enabled one to take the confirmation from
            val off = imported(list(routine), list(routine.copy(enabled = false)), currentCodes = codes("r1"))
            assertTrue(ready(off).actions.single().unconfirmed)
            assertFalse(ready(off).enabled)
            assertTrue("1234" in (off[RoutineStore.CODES_KEY] ?: codes("r1")))
        }
    }

    @Test
    fun anUnconfirmedRoutine_isNotSwitchedOnByTheStore() {
        val prefs = FakeRoutinePrefs()
        prefs.map.putAll(imported(list(exact), null))
        val store = RoutineStore(prefs)
        assertEquals(RoutineWrite.UNCONFIRMED, store.setEnabled("r1", true))
        assertFalse((entries(prefs.map["routines"]).single() as RoutineEntry.Ready).routine.enabled)
        assertEquals(RoutineWrite.OK, store.setEnabled("r1", false))
    }

    @Test
    fun anImportedEntryThatCannotBeReadHere_isStoredOffWithoutTheFilesCode() {
        val device = list(routine("r1", "tag-a").copy(enabled = false))
        for (id in listOf("r1", "r2")) {
            val values = imported(file(newer(id)), device, fileCodes = codes(id))
            val entry = entries(values["routines"]).single() as RoutineEntry.Blocked
            val o = JsonParser.parseString(entry.raw).asJsonObject
            assertFalse(o.get("enabled").asBoolean)
            assertTrue(o.getAsJsonArray("actions")[0].asJsonObject.get("unconfirmed").asBoolean)
            assertFalse("1234" in values[RoutineStore.CODES_KEY].orEmpty())
            // and again: the stored copy is off, the file's is not the same
            val again = imported(file(newer(id)), values["routines"], fileCodes = codes(id), currentCodes = values["routine_codes"])
            assertFalse("1234" in again[RoutineStore.CODES_KEY].orEmpty())
            assertFalse(JsonParser.parseString((entries(again["routines"]).single() as RoutineEntry.Blocked).raw)
                .asJsonObject.get("enabled").asBoolean)
        }
    }

    @Test
    fun anImportedEntryThatIsExactlyTheDevicesOne_staysAsItIs() {
        val device = file(newer("r1"))
        val values = imported(device, device, fileCodes = codes("r1"), currentCodes = codes("r1"))
        assertEquals(device, values["routines"])
        assertTrue("1234" in (values[RoutineStore.CODES_KEY] ?: codes("r1")))
    }

    @Test
    fun aDeviceEntryThatCannotBeReadAndIsOff_keepsItsIdOff() {
        val values = imported(list(plain), file(newer("r1", enabled = false)))
        assertFalse(ready(values).enabled)
    }

    private fun old(file: String?, device: String?, fileCodes: String? = null, deviceCodes: String? = null) =
        RoutineMigration.importOld(
            MigrationInput(
                mapOf(TriggerKind.NFC to "[]"), routines = file, codes = fileCodes, normalize = { it.orEmpty().lowercase() },
            ),
            MigrationInput(emptyMap(), routines = device, codes = deviceCodes, normalize = { it.orEmpty().lowercase() }),
        ) as MigrationResult.Done

    @Test
    fun anOldImport_leavesOutAnEntryItCannotReadAndItsCode() {
        val result = old(file(newer("r2")), list(routine("r1", "tag-a").copy(enabled = false)), fileCodes = codes("r2"))
        assertFalse(RoutineStore.KEY in result.values)
        assertFalse(RoutineStore.CODES_KEY in result.values)
        assertEquals(listOf(RepairProblem.ROUTINE_UNREADABLE), result.repairs.map { it.problem })
    }

    @Test
    fun anOldImport_tellsThatTheDevicesCodesCannotBeRead() {
        val result = old(list(plain), null, fileCodes = codes("r1"), deviceCodes = "broken{")
        assertFalse(RoutineStore.CODES_KEY in result.values)
        assertEquals(listOf(RepairProblem.CODES_UNREADABLE), result.repairs.map { it.problem })
    }

    /** A device entry of a newer version, with [starter] as its only one. */
    private fun unreadable(starter: String?) = file(
        JsonObject().apply {
            addProperty("schema", 3)
            addProperty("id", "mine")
            starter?.let { add("when", JsonParser.parseString("[$it]")) }
        },
    )

    @Test
    fun anOldImport_comparesAnUnreadableDeviceEntryByItsNameAndData() {
        val incoming = plain.copy(
            triggers = listOf(
                RoutineTrigger(
                    TriggerKind.BEACON, "new|1|2", TriggerEvent.ENTER,
                    data = JsonParser.parseString("""{"region":"Hall"}""").asJsonObject,
                ),
            ),
        )
        fun added(device: String) = entries(old(list(incoming), device).values["routines"])
            .filterIsInstance<RoutineEntry.Ready>().single().routine

        val same = """{"kind":"BEACON","source":"old|3|4","data":{"region":"Hall"}}"""
        assertEquals(RoutineMigration.NOTE_STARTER_IN_USE, added(unreadable(same)).note)
        assertTrue(added(unreadable("""{"kind":"NFC","source":"x"}""")).enabled)
        // what cannot be compared may be anything
        for (device in listOf(unreadable(null), unreadable("""{"kind":"SOLAR","source":"x"}"""))) {
            assertFalse(added(device).enabled)
            assertEquals(RoutineMigration.NOTE_IMPORTED, added(device).note)
        }
    }
}
