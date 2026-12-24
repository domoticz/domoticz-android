package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerAddBeaconTest {
    private val uuid = "c5eac9cc-4643-4e2c-a368-a7f3d5a34341"

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun uuidBytes(): IntArray = intArrayOf(
        0xc5, 0xea, 0xc9, 0xcc, 0x46, 0x43, 0x4e, 0x2c, 0xa3, 0x68, 0xa7, 0xf3, 0xd5, 0xa3, 0x43, 0x41,
    )

    private fun ibeacon(major: Int, minor: Int) =
        bytes(0x02, 0x15, *uuidBytes(), major shr 8, major and 0xFF, minor shr 8, minor and 0xFF, 0xC5)

    private fun altbeacon(major: Int, minor: Int) =
        bytes(0xBE, 0xAC, *uuidBytes(), major shr 8, major and 0xFF, minor shr 8, minor and 0xFF, 0xC5, 0x01)

    // ---- reading an advertisement -------------------------------------------------------------------------------

    @Test fun anIBeaconIsReadWithItsUnsignedMajorAndMinor() {
        assertEquals(TriggerAddBeacon.Seen(uuid, 65535, 258), TriggerAddBeacon.parse(mapOf(0x004C to ibeacon(65535, 258))))
        assertEquals(TriggerAddBeacon.Seen(uuid, 0, 0), TriggerAddBeacon.parse(mapOf(0x004C to ibeacon(0, 0))))
    }

    @Test fun anAltBeaconIsReadFromAnyCompany() {
        assertEquals(TriggerAddBeacon.Seen(uuid, 1, 2), TriggerAddBeacon.parse(mapOf(0x0118 to altbeacon(1, 2))))
    }

    @Test fun otherOrMalformedAdvertisementsGiveNothing() {
        assertNull(TriggerAddBeacon.parse(emptyMap()))
        // an iBeacon from a company other than Apple, too short, too long, a wrong type
        assertNull(TriggerAddBeacon.parse(mapOf(0x0118 to ibeacon(1, 2))))
        assertNull(TriggerAddBeacon.parse(mapOf(0x004C to ibeacon(1, 2).copyOf(22))))
        assertNull(TriggerAddBeacon.parse(mapOf(0x004C to ibeacon(1, 2).copyOf(24))))
        assertNull(TriggerAddBeacon.parse(mapOf(0x004C to ibeacon(1, 2).also { it[1] = 0x16 })))
        assertNull(TriggerAddBeacon.parse(mapOf(0x0118 to altbeacon(1, 2).copyOf(23))))
        assertNull(TriggerAddBeacon.parse(mapOf(0x004C to ByteArray(0))))
    }

    @Test fun theFirstReadableBeaconOfSeveralRecordsIsUsed() {
        assertEquals(TriggerAddBeacon.Seen(uuid, 3, 4), TriggerAddBeacon.parse(linkedMapOf(0x0006 to bytes(1, 2, 3), 0x004C to ibeacon(3, 4))))
    }

    // ---- what a scan collects -----------------------------------------------------------------------------------

    @Test fun aBeaconSeenAgainIsOneEntryWithItsStrongestSignalAndTheListIsStrongestFirst() {
        val c = TriggerAddBeacon.Collector()
        val a = TriggerAddBeacon.Seen(uuid, 1, 1)
        val b = TriggerAddBeacon.Seen(uuid, 1, 2)
        assertTrue(c.add(a, -80))
        assertTrue(c.add(b, -60))
        assertFalse(c.add(a, -50))
        assertEquals(listOf(a, b), c.list())
        assertEquals(2, c.size)
        // the same UUID in capitals is the same beacon
        assertFalse(c.add(a.copy(uuid = uuid.uppercase()), -90))
        assertEquals(2, c.size)
        c.clear()
        assertEquals(0, c.size)
    }

    @Test fun theListIsBoundedAndKeepsTheStrongestBeacons() {
        val c = TriggerAddBeacon.Collector(3)
        for (i in 1..3) assertTrue(c.add(TriggerAddBeacon.Seen(uuid, i, 0), -100 + i))
        // a weaker or equal one is dropped, a stronger one replaces the weakest
        assertFalse(c.add(TriggerAddBeacon.Seen(uuid, 9, 0), -120))
        assertFalse(c.add(TriggerAddBeacon.Seen(uuid, 9, 0), -99))
        assertTrue(c.add(TriggerAddBeacon.Seen(uuid, 9, 0), -10))
        assertEquals(3, c.size)
        assertEquals(listOf(9, 3, 2), c.list().map { it.major })
        for (i in 100..5000) c.add(TriggerAddBeacon.Seen(uuid, i, i), -50)
        assertEquals(3, c.size)
    }

    // ---- a typed beacon -----------------------------------------------------------------------------------------

    @Test fun aTypedBeaconUsesTheRulesOfBeaconInput() {
        val m = TriggerAddBeacon.manual("  $uuid ", "", " 65535")
        assertTrue(m.valid)
        assertEquals(uuid, m.uuid)
        assertEquals(0, m.major)
        assertEquals(65535, m.minor)
        assertNull(TriggerAddBeacon.manual("", "1", "1").uuid)
        assertNull(TriggerAddBeacon.manual("   ", "1", "1").uuid)
        assertNull(TriggerAddBeacon.manual(uuid, "65536", "1").major)
        assertNull(TriggerAddBeacon.manual(uuid, "1", "-1").minor)
        assertNull(TriggerAddBeacon.manual(uuid, "1", "1a").minor)
        assertFalse(TriggerAddBeacon.manual(uuid, "x", "1").valid)
        assertFalse(TriggerAddBeacon.manual(null, null, null).valid)
    }

    @Test fun aTypedUuidThatTheMonitorWouldRefuseIsRefused() {
        assertTrue(TriggerAddBeacon.runtimeUsable(uuid))
        assertTrue(TriggerAddBeacon.runtimeUsable(uuid.uppercase()))
        assertTrue(TriggerAddBeacon.runtimeUsable(uuid.replace("-", "")))
        assertFalse(TriggerAddBeacon.runtimeUsable("my beacon"))
        assertFalse(TriggerAddBeacon.runtimeUsable("c5eac9cc-4643-4e2c-a368-a7f3d5a3434"))
        assertNull(TriggerAddBeacon.manual("my beacon", "1", "1").uuid)
        assertNull(TriggerAddBeacon.manual("$uuid\u200E", "1", "1").uuid)
    }

    // ---- already added ------------------------------------------------------------------------------------------

    @Test fun theUuidIsComparedIgnoringCaseAndDashes() {
        assertTrue(TriggerAddBeacon.sameUuid(uuid.replace("-", ""), uuid.uppercase()))
        assertTrue(TriggerAddBeacon.sameUuid(" $uuid ", uuid.uppercase()))
        assertFalse(TriggerAddBeacon.sameUuid(null, uuid))
    }

    // ---- shown text ---------------------------------------------------------------------------------------------

    @Test fun aTypedOrStoredUuidIsShownSafely() {
        assertEquals("⟨U+202E⟩abc · 1/2", TriggerAddBeacon.label("\u202Eabc", 1, 2))
        assertEquals("$uuid · 1/2", TriggerAddBeacon.label(uuid, 1, 2))
        assertEquals(" · 0/0", TriggerAddBeacon.label(null, 0, 0))
    }

    // ---- name ---------------------------------------------------------------------------------------------------

    private val captured = AddTriggerState(kind = TriggerKind.BEACON, captured = uuid, major = 12, minor = 34)

    @Test fun theSuggestionIsTheStartOfTheUuidWithMajorAndMinor() {
        assertEquals("c5eac9cc 12/34", TriggerAddBeacon.suggestion(captured, emptyList()))
        assertEquals("", TriggerAddBeacon.suggestion(captured.copy(captured = null), emptyList()))
        assertEquals("", TriggerAddBeacon.suggestion(captured.copy(captured = "  "), emptyList()))
    }

    @Test fun theSuggestionNeverTakesTheNameOfAnotherBeacon() {
        val taken = listOf<String?>("c5eac9cc 12/34", null, " c5eac9cc 12/34 2 ")
        assertEquals("c5eac9cc 12/34 3", TriggerAddBeacon.suggestion(captured, taken))
        assertEquals("Door 2", TriggerAddBeacon.uniqueName("Door", listOf("Door")))
        assertEquals("Door", TriggerAddBeacon.uniqueName("Door", listOf("Gate")))
        assertEquals("", TriggerAddBeacon.uniqueName("", listOf("")))
    }

    @Test fun theSuggestionShowsHiddenCharactersOfATypedUuid() {
        assertEquals("⟨U+200E⟩ab 0/0", TriggerAddBeacon.suggestion(captured.copy(captured = "\u200Eab", major = 0, minor = 0), emptyList()))
    }

    // ---- the entry ----------------------------------------------------------------------------------------------

    @Test fun theEntryKeepsTheRawUuidAndTheNumbers() {
        val e = TriggerAddBeacon.entry(captured.copy(name = " Door "))
        assertEquals(uuid, e.id)
        assertEquals(12, e.major)
        assertEquals(34, e.minor)
        assertEquals("Door", e.name)
    }

    // ---- the scan never outlives the step -----------------------------------------------------------------------

    @Test fun aScanMayRunOnlyOnTheBeaconCaptureStepOfAResumedScreen() {
        val onStep = AddTriggerState(step = AddStep.CAPTURE, kind = TriggerKind.BEACON)
        assertTrue(TriggerAddBeacon.scanMayRun(onStep, true))
        assertFalse(TriggerAddBeacon.scanMayRun(onStep, false))
        assertFalse(TriggerAddBeacon.scanMayRun(onStep.copy(step = AddStep.NAME_REVIEW), true))
        assertFalse(TriggerAddBeacon.scanMayRun(onStep.copy(step = AddStep.SOURCE), true))
        assertFalse(TriggerAddBeacon.scanMayRun(onStep.copy(step = AddStep.NAME_REVIEW), true))
        assertFalse(TriggerAddBeacon.scanMayRun(onStep.copy(kind = TriggerKind.BLUETOOTH), true))
        assertFalse(TriggerAddBeacon.scanMayRun(onStep.copy(kind = null), true))
    }

    @Test fun readinessIsTheOneOfBluetooth() {
        assertEquals(TriggerAddBluetooth.Readiness.NO_HARDWARE, TriggerAddBeacon.readiness(false, true, true))
        assertEquals(TriggerAddBluetooth.Readiness.PERMISSION_NEEDED, TriggerAddBeacon.readiness(true, false, true))
        assertEquals(TriggerAddBluetooth.Readiness.OFF, TriggerAddBeacon.readiness(true, true, false))
        assertEquals(TriggerAddBluetooth.Readiness.READY, TriggerAddBeacon.readiness(true, true, true))
    }
}
