package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the conversion still asks of the claims older versions stored. */
class RoutineClaimsTest {
    private val stored = """{"version":1,"claims":[{"kind":"NFC","source":"tag-z"}]}"""

    private fun state(routines: String?, claims: String?, source: String) =
        RoutineClaims.state(RoutineJson.read(routines), RoutineClaims.read(claims), TriggerKind.NFC, source)

    @Test
    fun aNamedOrClaimedSourceIsClaimed() {
        val routines = file(json(routine("r1", "tag-a")))
        assertEquals(ClaimState.CLAIMED, state(routines, stored, "tag-a"))
        assertEquals(ClaimState.CLAIMED, state(routines, stored, "tag-z"))
        assertEquals(ClaimState.FREE, state(routines, stored, "tag-b"))
        assertEquals(ClaimState.CLAIMED, state(routines, "{broken", "tag-a"))
        assertEquals(ClaimState.FREE, state(null, null, "tag-a"))
    }

    @Test
    fun itCannotBeToldWithoutReadableAndCompleteClaims() {
        val routines = file(json(routine("r1", "tag-a")))
        for (claims in listOf(null, "{broken", """{"version":2,"claims":[]}""", """{"version":1,"claims":[],"incomplete":true}""")) {
            assertEquals(claims, ClaimState.UNKNOWN, state(routines, claims, "tag-b"))
        }
        assertEquals(ClaimState.UNKNOWN, state(null, "{broken", "tag-b"))
    }
}
