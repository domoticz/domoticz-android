package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class RoutineUpgradeTest {
    private class Prefs : UpgradePrefs {
        /** What the process reads. As with SharedPreferences, a failed commit changes it too. */
        val map = HashMap<String, Any>()

        /** What a later process reads; only a commit that worked gets there. */
        var disk: Map<String, Any>? = null
        val commits = AtomicInteger()
        var fail = false

        /** Runs inside a commit, before it changes anything. */
        var during: () -> Unit = {}

        override fun all(): Map<String, Any?> = synchronized(this) { HashMap(map) }

        override fun commit(strings: Map<String, String>, flags: Set<String>, removals: Set<String>): Boolean {
            commits.incrementAndGet()
            during()
            synchronized(this) {
                map.keys.removeAll(removals)
                map.putAll(strings)
                flags.forEach { map[it] = true }
                if (!fail) disk = HashMap(map)
                return !fail
            }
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

    private fun run(register: Boolean = false) = upgrade().ensure { it(register) }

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
        prefs.map["lastWifiConnection"] = lastWifi
        assertTrue(run() is UpgradeResult.Migrated)
        assertFalse(hasList())
        assertEquals(TriggerKind.values().toSet(), routines().flatMap { r -> r.triggers.map { it.kind } }.toSet())
        assertEquals(true, prefs.map[TriggerMigration.FLAG])
        assertEquals(true, prefs.map[RoutineUpgrade.MARKER])
        assertFalse("lastWifiConnection" in prefs.map)
        assertEquals("net", memory()!!.memory.ssid)
        assertEquals(1, prefs.commits.get())
    }

    private fun joined(ssid: String): List<String> {
        val store = RoutineStore(object : RoutinePrefs {
            override fun getString(key: String) = prefs.map[key] as? String
            override fun commit(values: Map<String, String>, removals: Set<String>) =
                prefs.commit(values, emptySet(), removals)
        })
        val step = WifiStep.of(store.changeWifi(ssid, "s1", "Home"), ssid, false).second ?: return emptyList()
        return StartDecision.of(store, Observed.Source(TriggerKind.WIFI, ssid), step.event, { it.orEmpty() })
            .without(step.skip).hits.map { it.routineId }
    }

    @Test fun anUpdateOnTheRememberedNetworkDoesNotJoinIt() {
        everyList()
        prefs.map["lastWifiConnection"] = lastWifi
        run()
        assertEquals(emptyList<String>(), joined("net"))
        assertFalse(prefs.map[RoutineFresh.KEY].toString().contains("\"wifi\":[{"))
    }

    @Test fun anUpdateWithAMemoryThatCannotBeReadDoesNotJoin() {
        prefs.map[TriggerKind.WIFI.prefKey] = "[${entry(""","ssid":"HomeNet"""")}]"
        prefs.map["remote_servers"] = servers
        prefs.map["lastWifiConnection"] = "[7"
        run()
        assertTrue(routines().single().let { r -> r.enabled && r.triggers.any { it.source == "HomeNet" && it.enabled } })
        assertEquals(emptyList<String>(), joined("HomeNet"))
    }

    @Test fun anUpdateDoesNotEnterABeaconThatIsInRange() {
        prefs.map[TriggerKind.BEACON.prefKey] = "[${entry(""","major":1,"minor":2""", id = "uuid-a")}]"
        prefs.map["remote_servers"] = servers
        run()
        val beacon = routines().single()
        val region = RoutineRegistrations.beacon(beacon.triggers.first { it.kind == TriggerKind.BEACON })!!.region
        val raw = RoutineFresh.registered(prefs.map[RoutineFresh.KEY] as String?, region, 0)
        assertTrue(beacon.id in RoutineFresh.beacon(raw, region, TriggerEvent.ENTER, 1000)!!.first)
    }

    private val lastWifi =
        """{"enabled":true,"ssid":"net","name":"N","switchIdx":4,"switchPassword":"1234","serverId":"s1","serverName":"Home"}"""

    private fun memory() = WifiMemories.read(
        prefs.map[WifiMemories.KEY] as String?, prefs.map[WifiMemories.CODES_KEY] as String?,
    )

    @Test fun theRememberedNetworkAloneIsWorkToDo() {
        prefs.map["lastWifiConnection"] = lastWifi
        prefs.map["remote_servers"] = servers
        assertEquals(UpgradeResult.Migrated(0), run())
        assertFalse("lastWifiConnection" in prefs.map)
        assertFalse(RoutineUpgrade.MARKER in prefs.map)
        val remembered = memory()!!
        assertEquals(4, remembered.memory.leaving.single().idx)
        assertEquals("1234", remembered.codes.getValue("0").code)
    }

    @Test fun ofAClaimedNetworkOnlyTheNameIsKept() {
        prefs.map["lastWifiConnection"] = lastWifi
        prefs.map["remote_servers"] = servers
        stored(
            RoutineFixtures.routine("r1")
                .copy(triggers = listOf(RoutineTrigger(TriggerKind.WIFI, "net", TriggerEvent.CONNECT))),
        )
        run()
        assertEquals(Remembered(WifiMemory("net", true, "", emptyList())), memory())
    }

    /** Claims that cannot be read: the action is left out, but never without a copy. */
    @Test fun anActionThatIsLeftOutAsItCannotBeToldIsBackedUpAndReported() {
        prefs.map["lastWifiConnection"] = lastWifi
        prefs.map["remote_servers"] = servers
        prefs.map[RoutineStore.CLAIMS_KEY] = "[7"
        run()
        assertEquals(emptyList<WifiLeaving>(), memory()!!.memory.leaving)
        assertEquals(lastWifi, prefs.map["lastWifiConnection_before_routines_unparsed_backup"])
        assertEquals(
            listOf(TriggerKind.WIFI to RepairProblem.WIFI_ACTION_DROPPED),
            RoutineRepairs.read(prefs.map[RoutineRepairs.KEY] as String?).map { it.kind to it.problem },
        )
    }

    @Test fun anUnreadableRememberedNetworkIsBackedUp() {
        prefs.map["lastWifiConnection"] = "[7"
        assertEquals(UpgradeResult.Migrated(1), run())
        assertFalse("lastWifiConnection" in prefs.map)
        assertNull(memory())
        assertEquals("[7", prefs.map["lastWifiConnection_before_routines_unparsed_backup"])
    }

    @Test fun aCodeThatFollowsNoServerWaitsForOne() {
        val raw = """{"enabled":true,"ssid":"net","switchIdx":4,"switchPassword":"1234"}"""
        prefs.map["lastWifiConnection"] = raw
        assertEquals(UpgradeResult.Waiting(UpgradeWait.NO_SERVER), run())
        assertEquals(raw, prefs.map["lastWifiConnection"])
    }

    @Test fun aFailedRegistrationIsNotRetriedAtOnce() {
        everyList()
        var time = 0L
        val upgrade = RoutineUpgrade(prefs, { oldRuns }, RoutineRunLog(runs), clock = { time }) {
            SpeechMatcher("", "", Locale.ROOT)::normalize
        }
        var asked = 0
        repeat(3) { upgrade.ensure { done -> asked++; done(false) } }
        assertEquals(1, asked)
        time += 15 * 60_000L
        upgrade.ensure { done -> asked++; done(true) }
        assertEquals(2, asked)
        assertFalse(RoutineUpgrade.MARKER in prefs.map)
    }

    @Test fun registersOutsideTheLock_andKeepsTheMarkerUntilItSucceeded() {
        everyList()
        var free = false
        var done: (Boolean) -> Unit = {}
        upgrade().ensure { answer ->
            done = answer
            val other = thread { RoutineStore.locked { free = true } }
            other.join(5_000)
        }
        assertTrue(free)
        assertEquals(true, prefs.map[RoutineUpgrade.MARKER])
        done(true)
        assertFalse(RoutineUpgrade.MARKER in prefs.map)
    }

    @Test fun secondRunChangesNothing() {
        everyList()
        val upgrade = upgrade()
        upgrade.ensure { it(true) }
        val after = HashMap(prefs.map)
        val commits = prefs.commits.get()
        assertEquals(UpgradeResult.Nothing, upgrade.ensure { it(true) })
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
        assertNull(prefs.disk)
        assertEquals(2, prefs.commits.get())
        val ids = routines().map { it.id }
        // the next process reads the file, which is as it was
        prefs.fail = false
        prefs.map.clear()
        prefs.map.putAll(before)
        run()
        assertEquals(ids, routines().map { it.id })
    }

    @Test fun afterAFailedCommitTheSameProcessRegistersAndWrites() {
        everyList()
        val upgrade = upgrade()
        prefs.fail = true
        assertEquals(UpgradeResult.Failed, upgrade.ensure { error("nothing is stored yet") })
        prefs.fail = false
        var registered = 0
        assertEquals(UpgradeResult.Nothing, upgrade.ensure { registered++; it(true) })
        assertEquals(1, registered)
        assertFalse(RoutineUpgrade.MARKER in prefs.disk!!)
        assertTrue(RoutineStore.KEY in prefs.disk!!)
        assertFalse(TriggerKind.values().any { it.prefKey in prefs.disk!! })
    }

    @Test fun anExceptionIsFailed_andOnlyItsClassIsLogged() {
        nfc(entry(password = "1234"))
        val logged = ArrayList<String>()
        val upgrade = RoutineUpgrade(prefs, { error("tag 1234") }, RoutineRunLog(runs), logged::add) { { it.orEmpty() } }
        assertEquals(UpgradeResult.Failed, upgrade.ensure { it(true) })
        assertEquals(listOf("IllegalStateException"), logged)
    }

    /** Fails for as long as [broken]. */
    private var broken = true

    private fun failing() = RoutineUpgrade(prefs, { if (broken) error("broken") else emptyMap() }, RoutineRunLog(runs)) {
        SpeechMatcher("", "", Locale.ROOT)::normalize
    }

    @Test fun discardIsOfferedOnlyAfterARetryThatFailed() {
        nfc(entry(password = "1234"))
        val upgrade = failing()
        assertEquals(UpgradeResult.Failed, upgrade.ensure { it(true) })
        assertEquals(UpgradeResult.Failed, upgrade.ensure { it(true) })
        assertFalse(upgrade.canDiscard())
        assertEquals(UpgradeDiscard.NOT_SAVED, upgrade.discard())
        assertTrue(TriggerKind.NFC.prefKey in prefs.map)

        assertEquals(UpgradeResult.Failed, upgrade.retry { it(true) })
        assertTrue(upgrade.canDiscard())
        broken = false
        assertTrue(upgrade.ensure { it(true) } is UpgradeResult.Migrated)
        assertFalse(upgrade.canDiscard())
        assertEquals(UpgradeDiscard.NOT_SAVED, upgrade.discard())
    }

    @Test fun discardConvertsInsteadWhenTheFailureHasPassed() {
        everyList()
        val upgrade = failing()
        upgrade.retry { it(true) }
        broken = false
        assertEquals(UpgradeDiscard.CONVERTED, upgrade.discard())
        assertTrue(TriggerKind.values().none { it.prefKey in prefs.map })
        assertTrue(prefs.map.keys.none { "_discarded" in it })
        assertTrue(RoutineStore.KEY in prefs.map)
        var registered = false
        upgrade.ensure { registered = true; it(true) }
        assertTrue(registered)
    }

    @Test fun discardBacksUpAndRemovesTheOldTriggersInOneCommit_andKeepsTheRoutines() {
        everyList()
        prefs.map["lastWifiConnection"] = "remembered"
        stored(RoutineFixtures.routine("mine", "tag-z"))
        val routines = prefs.map[RoutineStore.KEY]
        // an earlier copy that holds something else stays
        val nfcBackup = TriggerKind.NFC.prefKey + "_discarded_unparsed_backup"
        prefs.map[nfcBackup] = "older"
        val old = TriggerKind.values().map { it.prefKey } + "lastWifiConnection"
        val before = old.associateWith { prefs.map[it] }
        val upgrade = failing()
        upgrade.retry { it(true) }
        val commits = prefs.commits.get()
        assertEquals(UpgradeDiscard.DISCARDED, upgrade.discard())
        assertEquals(commits + 1, prefs.commits.get())
        assertTrue(old.none { it in prefs.map })
        assertEquals("older", prefs.map[nfcBackup])
        assertEquals(before[TriggerKind.NFC.prefKey], prefs.map[TriggerKind.NFC.prefKey + "_discarded_2_unparsed_backup"])
        old.filter { it != TriggerKind.NFC.prefKey }.forEach {
            assertEquals(before[it], prefs.map[it + "_discarded_unparsed_backup"])
        }
        assertEquals(routines, prefs.map[RoutineStore.KEY])
        // the next look has nothing to convert and discards nothing twice
        assertFalse(upgrade.canDiscard())
        broken = false
        assertEquals(UpgradeResult.Nothing, upgrade.ensure { it(true) })
    }

    @Test fun deletingTheBackupsRemovesThemAndNothingElse() {
        everyList()
        assertEquals(false, upgrade().hasBackups(UpgradeResult.Nothing))
        val result = run(register = true)
        val backups = prefs.map.keys.filter { it.endsWith("_unparsed_backup") }
        assertTrue(backups.isNotEmpty())
        val kept = HashMap(prefs.map).apply { keys.removeAll(backups.toSet()) }
        assertTrue(upgrade().hasBackups(result))
        assertTrue(upgrade().deleteBackups(result))
        assertEquals(kept, prefs.map)
        assertFalse(upgrade().hasBackups(result))
    }

    @Test fun discardRemovesNothingWhenTheBackupCannotBeWritten() {
        everyList()
        val before = HashMap(prefs.map)
        val upgrade = failing()
        upgrade.retry { it(true) }
        prefs.fail = true
        assertEquals(UpgradeDiscard.NOT_SAVED, upgrade.discard())
        assertEquals(before, prefs.map)
        assertNull(prefs.disk)
        assertTrue(upgrade.canDiscard())
    }

    private fun stored(vararg routines: Routine) {
        prefs.map[RoutineStore.KEY] = RoutineFixtures.file(*routines.map { RoutineFixtures.json(it) }.toTypedArray())
    }

    private fun lock() = nfc(entry(password = "1234"))

    @Test fun withoutClaimsKeyATriggerBesideStoredRoutinesStaysOn() {
        lock()
        stored(RoutineFixtures.routine("r1", "elsewhere"))
        assertTrue(run() is UpgradeResult.Migrated)
        val converted = routines().single { it.id != "r1" }
        assertTrue(converted.enabled)
        assertNull(converted.note)
        assertTrue(routines().single { it.id == "r1" }.enabled)
    }

    @Test fun withoutClaimsKeyAndAnEmptyRoutineListTheTriggerStaysOn() {
        lock()
        stored()
        run()
        assertTrue(routines().single().enabled)
    }

    /** The claims got lost; the routine that names the source still keeps the old action from running next to it. */
    @Test fun withoutClaimsKeyNothingRunsNextToTheRoutineThatNamesTheSource() {
        lock()
        stored(RoutineFixtures.routine("r1", "tag"))
        run()
        val (mine, old) = routines().partition { it.id == "r1" }
        assertTrue(mine.single().enabled)
        assertFalse(old.single().enabled)
        assertEquals("replaced_by:r1", old.single().note)
    }

    @Test fun withoutClaimsKeyAnActionTheRoutineHasIsNotConvertedTwice() {
        nfc(entry())
        stored(
            RoutineFixtures.routine("r1", "tag")
                .copy(actions = listOf(RoutineAction(4, "Door", false, RoutineCommand.FOLLOW_TRIGGER))),
        )
        run()
        assertEquals("r1", routines().single().id)
    }

    @Test fun crashAfterCommitOnlyRegisters() {
        everyList()
        run(register = false)
        val routines = prefs.map[RoutineStore.KEY]
        var registered = 0
        assertEquals(UpgradeResult.Nothing, upgrade().ensure { registered++; it(true) })
        assertEquals(1, registered)
        assertEquals(routines, prefs.map[RoutineStore.KEY])
        assertFalse(RoutineUpgrade.MARKER in prefs.map)
    }

    @Test fun registeringMayComeBackHere() {
        everyList()
        val upgrade = upgrade()
        var inner: UpgradeResult? = null
        upgrade.ensure { inner = upgrade.ensure { error("twice") }; it(true) }
        assertEquals(UpgradeResult.Nothing, inner)
    }

    @Test fun twoThreadsOneCommit() {
        everyList()
        val upgrade = upgrade()
        val inCommit = CountDownLatch(1)
        val release = CountDownLatch(1)
        prefs.during = {
            inCommit.countDown()
            release.await(10, TimeUnit.SECONDS)
        }
        val first = thread { upgrade.ensure { it(false) } }
        assertTrue(inCommit.await(10, TimeUnit.SECONDS))
        val second = thread { upgrade.ensure { it(false) } }
        second.join(500)
        // it waits for the lock, and does not go past a conversion that is not stored yet
        assertTrue(second.isAlive)
        release.countDown()
        first.join()
        second.join()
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
