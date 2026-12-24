package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class RoutineUpgradeTest {
    private class Prefs : UpgradePrefs {
        val map = HashMap<String, Any>()
        val commits = AtomicInteger()
        var fail = false

        @Synchronized
        override fun all(): Map<String, Any?> = HashMap(map)

        @Synchronized
        override fun commit(strings: Map<String, String>, flags: Set<String>, removals: Set<String>): Boolean {
            commits.incrementAndGet()
            // the file on disk, which a failed commit leaves alone
            if (fail) return false
            map.keys.removeAll(removals)
            map.putAll(strings)
            flags.forEach { map[it] = true }
            return true
        }
    }

    private class Runs : RoutineRunStore {
        val map = HashMap<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String): Boolean {
            map[key] = value
            return true
        }
    }

    private val names = mapOf(
        TriggerKind.NFC to "nfc_tags", TriggerKind.QR to "qr_codes", TriggerKind.WIFI to "wifi",
        TriggerKind.BLUETOOTH to "bluetooth", TriggerKind.BEACON to "beacon",
        TriggerKind.GEOFENCE to "geofence_locations", TriggerKind.SPEECH to "speech_commands",
    )
    private val servers = RoutineFixtures.servers()
    private val prefs = Prefs()
    private val runs = Runs()
    private var oldRuns = emptyMap<String, String>()

    private fun upgrade() = RoutineUpgrade(prefs, { oldRuns }, RoutineRunLog(runs)) {
        SpeechMatcher("", "", Locale.ROOT)::normalize
    }

    private fun run(register: Boolean = false) = upgrade().ensure { register }

    private fun entry(extra: String = "", id: String = "tag", password: String = "", enabled: Boolean = true) =
        """{"enabled":$enabled,"id":"$id","name":"N","switchIdx":4,"switchName":"Door","switchPassword":"$password"$extra}"""

    private fun nfc(vararg entries: String) {
        prefs.map[TriggerKind.NFC.prefKey] = "[${entries.joinToString()}]"
        prefs.map["remote_servers"] = servers
    }

    private fun everyList() {
        for ((kind, name) in names) {
            prefs.map[kind.prefKey] = javaClass.getResourceAsStream("/triggers/$name.json")!!.reader().readText()
        }
        prefs.map["remote_servers"] = servers
    }

    private fun routines() = (RoutineJson.read(prefs.map[RoutineStore.KEY] as String?) as RoutineList.Ok)
        .entries.map { (it as RoutineEntry.Ready).routine }

    private fun hasList() = TriggerKind.values().any { it.prefKey in prefs.map }

    @Test fun everyKindMigrates() {
        everyList()
        prefs.map["lastWifiConnection"] = "{}"
        assertTrue(run() is UpgradeResult.Migrated)
        assertFalse(hasList())
        assertEquals(TriggerKind.values().toSet(), routines().flatMap { r -> r.triggers.map { it.kind } }.toSet())
        assertEquals(true, prefs.map[TriggerMigration.FLAG])
        assertEquals(true, prefs.map[RoutineUpgrade.MARKER])
        assertEquals("{}", prefs.map["lastWifiConnection"])
        assertEquals(1, prefs.commits.get())
    }

    @Test fun secondRunChangesNothing() {
        everyList()
        val upgrade = upgrade()
        upgrade.ensure { true }
        val after = HashMap(prefs.map)
        val commits = prefs.commits.get()
        assertEquals(UpgradeResult.Nothing, upgrade.ensure { true })
        assertEquals(UpgradeResult.Nothing, run(register = true))
        assertEquals(after, prefs.map)
        assertEquals(commits, prefs.commits.get())
        assertFalse(RoutineUpgrade.MARKER in prefs.map)
    }

    @Test fun failedCommitKeepsListsOnDisk_andTheRerunGivesTheSameRoutines() {
        everyList()
        val before = HashMap(prefs.map)
        prefs.fail = true
        assertEquals(UpgradeResult.Failed, run())
        assertEquals(before, prefs.map)
        assertEquals(2, prefs.commits.get())
        prefs.fail = false
        run()
        val ids = routines().map { it.id }
        prefs.map.clear()
        prefs.map.putAll(before)
        run()
        assertEquals(ids, routines().map { it.id })
    }

    @Test fun crashAfterCommitOnlyRegisters() {
        everyList()
        run(register = false)
        val routines = prefs.map[RoutineStore.KEY]
        var registered = 0
        assertEquals(UpgradeResult.Nothing, upgrade().ensure { registered++; true })
        assertEquals(1, registered)
        assertEquals(routines, prefs.map[RoutineStore.KEY])
        assertFalse(RoutineUpgrade.MARKER in prefs.map)
    }

    @Test fun registeringMayComeBackHere() {
        everyList()
        val upgrade = upgrade()
        var inner: UpgradeResult? = null
        upgrade.ensure { inner = upgrade.ensure { error("twice") }; true }
        assertEquals(UpgradeResult.Nothing, inner)
    }

    @Test fun twoThreadsOneCommit() {
        everyList()
        val upgrade = upgrade()
        List(2) { thread { upgrade.ensure { false } } }.forEach { it.join() }
        assertEquals(1, prefs.commits.get())
    }

    @Test fun noServerWaits() {
        nfc(entry())
        prefs.map.remove("remote_servers")
        val before = HashMap(prefs.map)
        assertEquals(UpgradeResult.Waiting(UpgradeWait.NO_SERVER), run())
        prefs.map["remote_servers"] = "broken"
        assertEquals(UpgradeResult.Waiting(UpgradeWait.SERVERS_UNREADABLE), run())
        assertEquals(before["nfc_tags"], prefs.map["nfc_tags"])
        assertEquals(0, prefs.commits.get())
    }

    @Test fun entriesThatNameTheirServerDoNotWaitForOne() {
        nfc(entry(""","serverId":"s1","serverName":"Home""""))
        prefs.map["remote_servers"] = "broken"
        assertTrue(run() is UpgradeResult.Migrated)
        assertTrue(routines().single().enabled)
    }

    @Test fun aCodeWithoutServerWaitsAlsoAfterTheStamp() {
        nfc(entry(password = "1234"))
        prefs.map[TriggerMigration.FLAG] = true
        prefs.map.remove("remote_servers")
        assertEquals(UpgradeResult.Waiting(UpgradeWait.NO_SERVER), run())
    }

    @Test fun unreadableRoutinesWaitAndKeepLists() {
        nfc(entry())
        prefs.map[RoutineStore.KEY] = "broken{"
        assertEquals(UpgradeResult.Waiting(UpgradeWait.ROUTINES_UNREADABLE), run())
        assertTrue((prefs.map["nfc_tags"] as String).contains("\"serverId\":\"s1\""))
        assertEquals("broken{", prefs.map[RoutineStore.KEY])
        assertEquals(true, prefs.map[TriggerMigration.FLAG])
        assertFalse(RoutineUpgrade.MARKER in prefs.map)
    }

    @Test fun stampsBeforeMigrating() {
        nfc(entry())
        run()
        val routine = routines().single()
        assertEquals("s1", routine.serverId)
        assertFalse(routine.activeServer)
    }

    @Test fun existingBackupIsNotOverwritten() {
        nfc(entry())
        prefs.map["nfc_tags_before_routines_unparsed_backup"] = "older"
        run()
        assertEquals("older", prefs.map["nfc_tags_before_routines_unparsed_backup"])
        assertTrue("nfc_tags_before_routines_2_unparsed_backup" in prefs.map)
    }

    @Test fun runsSurvive() {
        nfc(entry())
        oldRuns = mapOf("nfc_tags|tag" to "5|FIRE|SENT")
        run()
        assertEquals(5L, RoutineRunLog(runs).last(routines().single().id)!!.eventTime)
    }

    @Test fun repairsStored() {
        nfc(entry(), "7")
        assertEquals(UpgradeResult.Migrated(1), run())
        val repair = RoutineRepairs.read(prefs.map[RoutineRepairs.KEY] as String?).single()
        assertEquals(RepairProblem.ENTRY_UNREADABLE, repair.problem)
        assertEquals(RepairOrigin.MIGRATION, repair.origin)
    }

    /** Unlike an import: what worked before goes on working, locks and codes included. */
    @Test fun guardedTriggerThatWorkedKeepsWorking_andOffStaysOff() {
        nfc(entry(password = "1234"), entry(id = "other", enabled = false))
        run()
        val (on, off) = routines()
        assertTrue(on.enabled)
        assertTrue(on.actions.single().exact)
        assertFalse(on.actions.single().unconfirmed)
        assertNull(on.note)
        assertFalse(off.enabled)
        val code = RoutineCodes.read(prefs.map[RoutineStore.CODES_KEY] as String?)!!.getValue(on.id).values.single()
        assertEquals("1234" to "s1", code.code to code.serverId)
    }
}
