package nl.hnogames.domoticz.triggers.routine

import androidx.work.ExistingWorkPolicy
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Test

class RoutineDispatchTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)

    private fun decide(source: String? = "tag-a", kind: TriggerKind = TriggerKind.NFC, event: TriggerEvent = TriggerEvent.FIRE) =
        DispatchDecision.of(store, kind, source, event)

    private fun own(ownMayFire: Boolean, vararg ids: String, unknown: Boolean = false) =
        DispatchDecision(ownMayFire, ids.toList(), unknown)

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
            override fun commit(values: Map<String, String>) = false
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
    fun theSameDirectionKeeps_theOppositeOneIsAppended() {
        assertEquals(ExistingWorkPolicy.KEEP, RoutineDispatcher.policy(null, RunDirection.ARRIVE))
        assertEquals(ExistingWorkPolicy.KEEP, RoutineDispatcher.policy(RunDirection.SCAN, RunDirection.SCAN))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, RoutineDispatcher.policy(RunDirection.ARRIVE, RunDirection.LEAVE))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, RoutineDispatcher.policy(RunDirection.LEAVE, RunDirection.ARRIVE))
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
}
