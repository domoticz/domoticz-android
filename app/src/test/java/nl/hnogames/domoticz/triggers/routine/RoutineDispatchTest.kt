package nl.hnogames.domoticz.triggers.routine

import androidx.work.ExistingWorkPolicy
import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineDispatchTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)

    private fun decide(source: String? = "tag-a", kind: TriggerKind = TriggerKind.NFC, event: TriggerEvent = TriggerEvent.FIRE) =
        DispatchDecision.of(store, kind, source, event)

    private fun own(ownMayFire: Boolean, vararg ids: String, unknown: Boolean = false) =
        DispatchDecision(ownMayFire, ids.toList(), unknown)

    private fun started(prefs: FakeRoutinePrefs) = StartDecision.of(
        RoutineStore(prefs), Observed.Source(TriggerKind.NFC, "tag-a"), TriggerEvent.FIRE,
    ) { it.orEmpty() }

    @Test
    fun startingReadsNoClaims() {
        val prefs = FakeRoutinePrefs()
        prefs.map[RoutineStore.KEY] = file(json(routine("r1")))
        prefs.map[RoutineStore.CLAIMS_KEY] = "nonsense"
        assertEquals(StartDecision(listOf(StarterHit("r1", "tag-a", "")), false), started(prefs))
    }

    @Test
    fun oneEventStartsEachRoutineOnce_andSaysWhatItCannotRead() {
        val prefs = FakeRoutinePrefs()
        val twice = routine("r1", "tag-a", "tag-a")
        prefs.map[RoutineStore.KEY] = file(json(twice), json(routine("r2")), """{"id":"r9"}""")
        val decision = started(prefs)
        assertEquals(listOf("r1", "r2"), decision.hits.map { it.routineId })
        assertTrue(decision.unreadable)
        prefs.map[RoutineStore.KEY] = "nonsense"
        assertEquals(StartDecision(emptyList(), true), started(prefs))
        prefs.map.clear()
        assertEquals(StartDecision(emptyList(), false), started(prefs))
    }

    @Test
    fun noRoutinesAtAll_leavesTheSourceAsItWas() {
        assertEquals(own(true), decide())
        assertEquals(own(true), decide(null))
        assertEquals(emptySet<String>(), prefs.map.keys)
    }

    @Test
    fun claimedSource_doesNotFireItsOwnAction_andStartsItsRoutine() {
        store.save(routine("r1", "tag-a"))
        assertEquals(own(false, "r1"), decide())
        assertEquals(own(true), decide("tag-b"))
    }

    @Test
    fun twoRoutinesOnOneSource_bothStart() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r2", "tag-a"))
        assertEquals(own(false, "r1", "r2"), decide())
    }

    @Test
    fun disabledRoutine_stillClaims_butDoesNotStart() {
        store.save(routine("r1", "tag-a").copy(enabled = false))
        assertEquals(own(false), decide())
    }

    @Test
    fun damagedRoutine_stillClaims() {
        store.save(routine("r1", "tag-a"))
        prefs.map[RoutineStore.KEY] = file("""{"schema":1,"id":"r1","when":"?"}""")
        assertEquals(own(false), decide())
    }

    @Test
    fun unreadableStorage_isUnknown() {
        prefs.map[RoutineStore.KEY] = "{broken"
        prefs.map[RoutineStore.CLAIMS_KEY] = "{broken"
        assertEquals(own(false, unknown = true), decide())
    }

    @Test
    fun aStoreThatThrows_isUnknown() {
        val throwing = RoutineStore(object : RoutinePrefs {
            override fun getString(key: String): String = throw ClassCastException()
            override fun commit(values: Map<String, String>, removals: Set<String>) = false
        })
        assertEquals(DispatchDecision.UNREADABLE, DispatchDecision.of(throwing, TriggerKind.NFC, "tag-a", TriggerEvent.FIRE))
    }

    @Test
    fun leavingAClaimedWifi_doesNotFireItsOwnAction() {
        store.save(
            routine("w").copy(triggers = listOf(RoutineTrigger(TriggerKind.WIFI, "Home", TriggerEvent.CONNECT)))
        )
        assertEquals(own(false, "w"), decide("Home", TriggerKind.WIFI, TriggerEvent.CONNECT))
        assertEquals(own(false), decide("Home", TriggerKind.WIFI, TriggerEvent.DISCONNECT))
    }

    @Test
    fun aWaitingRunGetsTheTimeOfTheNewestEventOfItsDirection() {
        val one = StarterRef(TriggerKind.GEOFENCE, "7", TriggerEvent.ENTER)
        val other = one.copy(source = "8")
        val queued = QueuePlan.next(null, RunDirection.ARRIVE, 1_000, latest = one).queued
        val log = RoutineRunLog(object : RoutineRunStore {
            val map = HashMap<String, String>()
            override fun get(key: String) = map[key]
            override fun put(key: String, value: String) = true.also { map[key] = value }
        })
        log.queue("r1", QueuePlan.next(queued, RunDirection.ARRIVE, 2_000, latest = other).queued)
        assertEquals(listOf(one, other), QueuePlan.starters(one, queued.generation, log.queued("r1")))
        assertEquals(listOf(one), QueuePlan.starters(one, queued.generation + 1, log.queued("r1")))

        val first = QueuePlan.next(null, RunDirection.ARRIVE, 1_000)
        assertEquals(QueuePlan(ExistingWorkPolicy.KEEP, QueuedRun(RunDirection.ARRIVE, 0, 1_000)), first)
        val later = 1_000 + RoutineExecution.MAX_AGE_MS + 1
        val again = QueuePlan.next(first.queued, RunDirection.ARRIVE, later)
        assertEquals(ExistingWorkPolicy.KEEP, again.policy)
        assertEquals(later, QueuePlan.eventTime(1_000, first.queued.generation, again.queued))
    }

    @Test
    fun afterTheClockIsSetBack_theLatestEventsOwnTimeIsUsed() {
        val before = QueuePlan.next(null, RunDirection.ARRIVE, 10_000_000)
        val after = QueuePlan.next(before.queued, RunDirection.ARRIVE, 2_000)
        assertEquals(2_000, after.queued.eventTime)
        assertEquals(2_000, QueuePlan.eventTime(10_000_000, before.queued.generation, after.queued))
    }

    @Test
    fun theOppositeDirectionIsAppended_andLeavesTheEarlierRunItsTime() {
        val arrive = QueuePlan.next(null, RunDirection.ARRIVE, 1_000)
        val leave = QueuePlan.next(arrive.queued, RunDirection.LEAVE, 2_000)
        val back = QueuePlan.next(leave.queued, RunDirection.ARRIVE, 3_000)
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, leave.policy)
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, back.policy)
        assertEquals(1_000, QueuePlan.eventTime(1_000, arrive.queued.generation, leave.queued))
        assertEquals(1_000, QueuePlan.eventTime(1_000, arrive.queued.generation, back.queued))
        assertEquals(2_000, QueuePlan.eventTime(2_000, leave.queued.generation, back.queued))
        assertEquals(5, QueuePlan.eventTime(5, 0, null))
    }

    @Test
    fun theQueuedRunIsStored() {
        val log = RoutineRunLog(object : RoutineRunStore {
            val map = HashMap<String, String>()
            override fun get(key: String) = map[key]
            override fun put(key: String, value: String): Boolean {
                map[key] = value
                return true
            }
        })
        assertNull(log.queued("r1"))
        log.queue("r1", QueuedRun(RunDirection.LEAVE, 3, 42))
        assertEquals(QueuedRun(RunDirection.LEAVE, 3, 42), log.queued("r1"))
    }

    @Test
    fun theRunIsStoredBeforeItIsEnqueued_andTakenBackWhenThatThrows() {
        val map = HashMap<String, String>()
        val log = RoutineRunLog(object : RoutineRunStore {
            override fun get(key: String) = map[key]
            override fun put(key: String, value: String): Boolean {
                map[key] = value
                return true
            }
        })
        val first = QueuedRun(RunDirection.ARRIVE, 0, 1)
        val second = QueuedRun(RunDirection.LEAVE, 1, 2)
        assertThrows(IllegalStateException::class.java) { queueThen(log, "r1", first) { error("no") } }
        assertNull(log.queued("r1"))
        assertEquals(first, queueThen(log, "r1", first) { log.queued("r1") })
        assertThrows(IllegalStateException::class.java) { queueThen(log, "r1", second) { error("no") } }
        assertEquals(first, log.queued("r1"))
    }

    @Test
    fun aRoutineThatCannotBeQueuedIsReported_andTheOthersAreStillQueued() {
        val failed = mutableListOf<String>()
        val queued = queueAll(listOf("a", "b", "c"), { if (it == "b") error("no") else it }, { id, _ -> failed.add(id) })
        assertEquals(listOf("a", "c"), queued)
        assertEquals(listOf("b"), failed)
    }

    @Test
    fun theAppsNotificationSettingsAreFollowed() {
        assertTrue(RoutineNotifications.wanted(true, emptyList(), "text"))
        assertFalse(RoutineNotifications.wanted(false, emptyList(), "text"))
        assertFalse(RoutineNotifications.wanted(true, listOf("text"), "text"))
        assertTrue(RoutineNotifications.wanted(true, null, "text"))
        assertFalse(RoutineNotifications.wanted(false, null, "text"))
    }

    @Test
    fun countdown_endsOnceWhenAllPartsAreDone() {
        var ended = 0
        Countdown(0, { ended++ })
        assertEquals(1, ended)
        val two = Countdown(2, { ended++ })
        two.done()
        assertEquals(1, ended)
        two.done()
        two.done()
        assertEquals(2, ended)
    }

    @Test
    fun offRightAfterOnIsAppended_theSameWordAgainIsKept() {
        val on = QueuePlan.next(null, RunDirection.SCAN, 1_000, SpeechAction.ON)
        assertEquals(ExistingWorkPolicy.KEEP, QueuePlan.next(on.queued, RunDirection.SCAN, 2_000, SpeechAction.ON).policy)
        val off = QueuePlan.next(on.queued, RunDirection.SCAN, 2_000, SpeechAction.OFF)
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, off.policy)
        assertEquals(QueuedRun(RunDirection.SCAN, 1, 2_000, SpeechAction.OFF), off.queued)
        assertEquals(1_000, QueuePlan.eventTime(1_000, on.queued.generation, off.queued))
    }

    @Test
    fun theQueuedWordIsStored_andAnEntryWithoutOneStillReads() {
        val map = HashMap<String, String>()
        val log = RoutineRunLog(object : RoutineRunStore {
            override fun get(key: String) = map[key]
            override fun put(key: String, value: String): Boolean {
                map[key] = value
                return true
            }
        })
        log.queue("r1", QueuedRun(RunDirection.SCAN, 2, 42, SpeechAction.OFF))
        assertEquals(SpeechAction.OFF, log.queued("r1")!!.spoken)
        map["queued|r1"] = """{"direction":"SCAN","generation":0,"time":1}"""
        assertEquals(QueuedRun(RunDirection.SCAN, 0, 1, SpeechAction.TOGGLE), log.queued("r1"))
    }

    @Test
    fun aStarterThatIsOff_doesNotStart_butStillClaims() {
        val r = routine("r1", "tag-a")
        assertEquals(RoutineWrite.OK, store.save(r.copy(triggers = r.triggers.map { it.copy(enabled = false) })))
        assertEquals(own(false), decide())
    }
}
