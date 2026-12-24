package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineRepairsTest {
    private val unusable = MigrationRepair(TriggerKind.NFC, 1, RepairProblem.ENTRY_UNUSABLE, "Door")
    private val list = MigrationRepair(TriggerKind.QR, -1, RepairProblem.LIST_UNREADABLE)

    private fun added(vararg repairs: MigrationRepair, raw: String? = null) =
        RoutineRepairs.add(raw, repairs.toList(), RepairOrigin.MIGRATION)

    @Test fun roundTrip() {
        val raw = added(unusable, list).getValue(RoutineRepairs.KEY)
        assertEquals(
            listOf(
                StoredRepair(TriggerKind.NFC, 1, RepairProblem.ENTRY_UNUSABLE, "Door", RepairOrigin.MIGRATION),
                StoredRepair(TriggerKind.QR, -1, RepairProblem.LIST_UNREADABLE, null, RepairOrigin.MIGRATION),
            ),
            RoutineRepairs.read(raw),
        )
        assertTrue(added(unusable, raw = raw).isEmpty())
        val more = RoutineRepairs.add(raw, listOf(unusable), RepairOrigin.IMPORT).getValue(RoutineRepairs.KEY)
        assertEquals(3, RoutineRepairs.read(more).size)
    }

    @Test fun holdsNoCode_noNetworkNameAndNoAddress() {
        val raw = added(
            MigrationRepair(TriggerKind.WIFI, 0, RepairProblem.CODE_SERVER_UNKNOWN, "HomeNet"),
            MigrationRepair(TriggerKind.BLUETOOTH, 0, RepairProblem.ENTRY_UNUSABLE, "AA:BB:CC:DD:EE:FF"),
        ).getValue(RoutineRepairs.KEY)
        assertFalse(raw.contains("HomeNet"))
        assertFalse(raw.contains("AA:BB"))
        assertEquals(2, RoutineRepairs.read(raw).size)
    }

    @Test fun dismiss() {
        val prefs = FakeRoutinePrefs()
        prefs.map.putAll(added(unusable, list))
        val store = RoutineStore(prefs)
        val first = store.repairs().first()
        assertEquals(RoutineWrite.OK, store.dismissRepair(first))
        assertEquals(listOf(TriggerKind.QR), store.repairs().map { it.kind })
        assertEquals(RoutineWrite.INVALID, store.dismissRepair(first))
    }

    @Test fun anUnreadableValueIsBackedUpAndUnknownItemsStay() {
        assertEquals("broken{", added(unusable, raw = "broken{")[RoutineStore.backupKey(RoutineRepairs.KEY)])
        val later = """[{"problem":"SOMETHING_NEW"}]"""
        val raw = added(unusable, raw = later).getValue(RoutineRepairs.KEY)
        assertTrue(raw.contains("SOMETHING_NEW"))
        assertEquals(1, RoutineRepairs.read(raw).size)
    }
}
