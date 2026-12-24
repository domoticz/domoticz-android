package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** The whole chain with routines owning their starters: old data, conversion, then each firing point. */
class RoutineFlipTest {
    /** The default preferences, as the upgrade and the store see them. */
    private class Device : UpgradePrefs, RoutinePrefs {
        val map = HashMap<String, Any>()
        var commits = 0

        /** Runs inside a commit, before it changes anything. */
        var during: () -> Unit = {}

        override fun all(): Map<String, Any?> = HashMap(map)

        override fun commit(strings: Map<String, String>, flags: Set<String>, removals: Set<String>): Boolean {
            during()
            commits++
            map.keys.removeAll(removals)
            map.putAll(strings)
            flags.forEach { map[it] = true }
            return true
        }

        override fun getString(key: String): String? = map[key] as String?

        override fun commit(values: Map<String, String>, removals: Set<String>) = commit(values, emptySet(), removals)
    }

    private class Runs : RoutineRunStore {
        val map = HashMap<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String): Boolean {
            map[key] = value
            return true
        }
    }

    /** One starter of a kind: the entry that is stored and what the phone sees for it. */
    private class Old(val kind: TriggerKind, val fields: String, val seen: Observed, val event: TriggerEvent)

    private fun old(kind: TriggerKind, n: Int): Old {
        val arrive = TriggerEvent.ENTER
        return when (kind) {
            TriggerKind.NFC -> Old(kind, """"id":"tag$n"""", Observed.Source(kind, "tag$n"), TriggerEvent.FIRE)
            TriggerKind.QR -> Old(kind, """"id":"code$n"""", Observed.Source(kind, "code$n"), TriggerEvent.FIRE)
            TriggerKind.WIFI -> Old(kind, """"ssid":"net$n"""", Observed.Source(kind, "net$n"), TriggerEvent.CONNECT)
            TriggerKind.BLUETOOTH -> Old(
                kind, """"id":"00:11:22:33:44:0$n"""", Observed.Bluetooth("00:11:22:33:44:0$n", null),
                TriggerEvent.CONNECT,
            )
            TriggerKind.BEACON ->
                Old(kind, """"id":"uuid-$n","major":1,"minor":$n""", Observed.Beacon("Beacon $n"), arrive)
            TriggerKind.GEOFENCE -> Old(
                kind, """"id":$n,"radius":100,"latLng":{"latitude":52.0,"longitude":5.0}""",
                Observed.Source(kind, "$n"), arrive,
            )
            TriggerKind.SPEECH -> Old(kind, """"id":"phrase $n"""", Observed.Speech("phrase $n"), TriggerEvent.FIRE)
        }
    }

    private fun entry(old: Old, n: Int, switchIdx: Int, enabled: Boolean) =
        """{${old.fields},"name":"${if (old.kind == TriggerKind.BEACON) "Beacon $n" else "Name $n"}",""" +
            """"enabled":$enabled,"switchIdx":$switchIdx,"switchName":"D","switchPassword":"","serverId":"s1","serverName":"Home"}"""

    private val normalize = SpeechMatcher("", "", Locale.ROOT)::normalize
    private val kinds = TriggerKind.values()

    // of every kind: 1 is on, 2 is off, 3 was taken over by a routine of today
    private fun switchIdx(kind: TriggerKind, n: Int) = n * 100 + kind.ordinal + 1

    private fun lists(vararg numbers: Int) = kinds.associate { kind ->
        kind.prefKey to numbers.joinToString(",", "[", "]") { entry(old(kind, it), it, switchIdx(kind, it), it != 2) }
    }

    private val device = Device()
    private val runs = Runs()

    private fun upgrade() = RoutineUpgrade(device, { emptyMap() }, RoutineRunLog(runs)) { normalize }

    private fun store() = RoutineStore(device, claimFree = true)

    /** A routine per kind, with a check, that took the trigger number 3 over; saved as today, which claims it. */
    private fun takeOver(): List<Routine> {
        val scratch = Device()
        scratch.map.putAll(lists(3))
        scratch.map["remote_servers"] = RoutineFixtures.servers()
        RoutineUpgrade(scratch, { emptyMap() }, RoutineRunLog(Runs())) { normalize }.ensure { it(true) }
        val converted = RoutineStore(scratch).ready()
        val today = RoutineStore(device)
        return kinds.map { kind ->
            val triggers = converted.flatMap { it.triggers }.filter { it.kind == kind }
            val mine = RoutineFixtures.routine("mine-${kind.name}").copy(
                name = "Mine ${kind.name}", triggers = triggers, checks = listOf(RoutineCheck.TimeWindow(60, 120)),
            )
            assertTrue(today.saveEdited(mine, null, schema2 = true, normalize = normalize) is RoutineSave.Saved)
            mine
        }
    }

    private fun oldData(): List<Routine> {
        device.map["remote_servers"] = RoutineFixtures.servers()
        val mine = takeOver()
        device.map.putAll(lists(1, 2, 3))
        return mine
    }

    private fun started(seen: Observed, event: TriggerEvent): List<Routine> {
        val routines = store().ready()
        return StarterMatch.hits(routines, seen, event, normalize)
            .map { hit -> routines.single { it.id == hit.routineId } }
    }

    private fun checkFiringPoints(mine: List<Routine>) {
        for (kind in kinds) {
            val on = old(kind, 1)
            var lists = false
            var runs = emptyList<Routine>()
            FiringPath.run(true, { runs = started(on.seen, on.event) }, { lists = true })
            assertFalse(lists)
            assertEquals(kind.name, listOf(switchIdx(kind, 1)), runs.flatMap { r -> r.actions.map { it.idx } })

            val off = old(kind, 2)
            assertEquals(kind.name, emptyList<Routine>(), started(off.seen, off.event))

            val taken = old(kind, 3)
            val routine = started(taken.seen, taken.event).single()
            assertEquals("mine-${kind.name}", routine.id)
            assertEquals(mine.single { it.id == routine.id }.checks, routine.checks)
        }
        // the old action of what was taken over is nowhere left to run without the check
        val unchecked = store().ready().filter { it.enabled && it.checks.isEmpty() }.flatMap { r -> r.actions.map { it.idx } }
        assertFalse(unchecked.any { it >= 300 })
    }

    @Test
    fun everyOldTriggerRunsOnce_andATakenOverOneOnlyWithItsChecks() {
        val mine = oldData()
        assertTrue(upgrade().ensure { it(true) } is UpgradeResult.Migrated)
        assertFalse(kinds.any { it.prefKey in device.map })
        checkFiringPoints(mine)
        assertEquals(listOf("Beacon 1", "Beacon 3"), RoutineRegistrations.beacons(store().list())!!.map { it.region }.sorted())
        assertEquals(listOf(1, 3), RoutineRegistrations.places(store().list())!!.map { it.id }.sorted())
    }

    @Test
    fun aSecondStartConvertsNothing() {
        val mine = oldData()
        upgrade().ensure { it(true) }
        val after = HashMap(device.map)
        val commits = device.commits
        assertEquals(UpgradeResult.Nothing, upgrade().ensure { error("registered already") })
        assertEquals(after, device.map)
        assertEquals(commits, device.commits)
        checkFiringPoints(mine)
    }

    @Test
    fun aProcessKilledBeforeTheCommitStartsOverCleanly() {
        val mine = oldData()
        val before = HashMap(device.map)
        device.during = { throw IllegalStateException("killed") }
        assertEquals(UpgradeResult.Failed, upgrade().ensure { error("nothing is stored") })
        assertEquals(before, device.map)
        device.during = {}
        assertTrue(upgrade().ensure { it(true) } is UpgradeResult.Migrated)
        checkFiringPoints(mine)
    }

    @Test
    fun oldDataThatIsBackIsSeenAfterAReset() {
        val upgrade = upgrade()
        assertEquals(UpgradeResult.Nothing, upgrade.ensure { it(true) })
        device.map["remote_servers"] = RoutineFixtures.servers()
        device.map.putAll(lists(1))
        assertEquals(UpgradeResult.Nothing, upgrade.ensure { it(true) })
        upgrade.reset()
        assertTrue(upgrade.ensure { it(true) } is UpgradeResult.Migrated)
    }

    private fun imports(): ImportPlan =
        RoutineImport.plan(mapOf("darkTheme" to true), device.all(), ownStarters = true) { normalize }

    @Test
    fun anEmptyListNeverBlocksAnImport() {
        for (empty in listOf("", " ", "[]", "null")) {
            device.map[TriggerKind.NFC.prefKey] = empty
            assertTrue(imports() is ImportPlan.Write)
        }
    }

    @Test
    fun aListThatCannotBeConvertedIsReported_andThenDoesNotBlockAnImport() {
        device.map["remote_servers"] = RoutineFixtures.servers()
        device.map[TriggerKind.NFC.prefKey] = "[7"
        assertEquals(ImportRefusal.NOT_CONVERTED, (imports() as ImportPlan.Refused).reason)
        assertEquals(UpgradeResult.Migrated(1), upgrade().ensure { it(true) })
        assertNull(device.map[TriggerKind.NFC.prefKey])
        assertEquals(RepairProblem.LIST_UNREADABLE, RoutineRepairs.read(device.getString(RoutineRepairs.KEY)).single().problem)
        assertTrue(imports() is ImportPlan.Write)
    }

    @Test
    fun aWaitingNoticeThatCouldNotBeShownIsNotToldYet() {
        val log = RoutineRunLog(runs)
        var tried = 0
        repeat(2) { log.takeWaitingNotice("NO_SERVER") { tried++; false } }
        log.takeWaitingNotice("NO_SERVER") { tried++; true }
        log.takeWaitingNotice("NO_SERVER") { tried++; true }
        assertEquals(3, tried)
    }

    @Test
    fun aWaitingConversionIsToldOncePerReason() {
        val log = RoutineRunLog(runs)
        var told = 0
        repeat(2) { log.takeWaitingNotice("NO_SERVER") { told++; true } }
        assertEquals(1, told)
        log.takeWaitingNotice("NEWER") { told++; true }
        assertEquals(2, told)
    }
}
