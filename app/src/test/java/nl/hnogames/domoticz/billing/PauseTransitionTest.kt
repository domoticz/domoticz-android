package nl.hnogames.domoticz.billing

import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.ui.routines.KindMaster
import nl.hnogames.domoticz.ui.routines.StarterSideEffects
import org.junit.Assert.assertEquals
import org.junit.Test

class PauseTransitionTest {
    private var applied = false
    private var stored = setOf(StarterKind.WIFI, StarterKind.BEACON, StarterKind.GEOFENCE)
    private val done = mutableListOf<String>()

    private val effects = object : StarterSideEffects {
        override fun masterChanged(kind: StarterKind, on: Boolean) {
            done += "$kind $on"
        }
    }

    private fun run(paused: Boolean, atStart: Boolean = false) = PauseTransition(
        applied = { applied },
        keep = { applied = it },
        stored = { stored },
        forgetWifi = { done += "forget" },
        follow = { before, after -> KindMaster.follow(before, after, effects) { throw it } },
    ).run(paused, atStart)

    @Test fun aPauseStopsEachKindThatIsOnOnce() {
        run(true)
        run(true)
        assertEquals(listOf("WIFI false", "BEACON false", "GEOFENCE false"), done)
    }

    @Test fun aNewProcessStopsThemAgain() {
        applied = true
        run(true, atStart = true)
        assertEquals(listOf("WIFI false", "BEACON false", "GEOFENCE false"), done)
    }

    @Test fun aRenewalForgetsTheNetworkBeforeItStartsThemAgain() {
        applied = true
        run(false)
        run(false)
        assertEquals(listOf("forget", "WIFI true", "BEACON true", "GEOFENCE true"), done)
    }

    @Test fun aRenewalThatWasNotFinishedIsDoneAtTheNextStart() {
        applied = true
        run(false, atStart = true)
        assertEquals("forget", done.first())
        assertEquals(false, applied)
    }

    @Test fun aStartWithoutAChangeDoesNothing() {
        run(false, atStart = true)
        assertEquals(emptyList<String>(), done)
    }
}
