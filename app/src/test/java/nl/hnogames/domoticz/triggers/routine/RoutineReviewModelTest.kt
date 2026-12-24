package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import nl.hnogames.domoticz.ui.triggers.routine.ReviewGroup
import nl.hnogames.domoticz.ui.triggers.routine.ReviewRead
import nl.hnogames.domoticz.ui.triggers.routine.RoutineActionRules
import nl.hnogames.domoticz.ui.triggers.routine.RoutineReviewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineReviewModelTest {
    private fun waiting(id: String) = RoutineMigration.unconfirmed(
        routine(id).let { r -> r.copy(actions = r.actions.map { it.copy(exact = true) }) },
    )

    private fun items(vararg routines: Routine, code: Boolean = false, read: ReviewRead? = ReviewRead.ORDINARY) =
        RoutineReviewModel.items(routines.toList(), { _, _ -> read }, { code }) { it.orEmpty() }

    @Test
    fun unreadableNotSelectable() {
        for ((read, group) in listOf(ReviewRead.UNREADABLE to ReviewGroup.UNREADABLE, null to ReviewGroup.READING)) {
            val items = items(waiting("r1"), read = read)
            assertEquals(group, items.single().group)
            assertTrue(RoutineReviewModel.all(items).isEmpty())
            assertTrue(RoutineReviewModel.selected(items, mapOf("r1" to items.single().baseline)).isEmpty())
        }
    }

    @Test
    fun sceneWithLockIsGuarded() {
        val refused = RoutineActionRules.Result.Refused(RoutineRefusal.MEMBER_GUARDED)
        assertEquals(ReviewRead.GUARDED, RoutineReviewModel.read(refused))
        val items = items(waiting("r1"), read = ReviewRead.GUARDED)
        assertEquals(ReviewGroup.SINGLE, items.single().group)
        assertTrue(items.single().guarded)
        assertTrue(RoutineReviewModel.all(items).isEmpty())
    }

    @Test
    fun aCodeOrAnAllowedActionIsConfirmedOnItsOwn() {
        assertEquals(ReviewGroup.SINGLE, items(waiting("r1"), code = true).single().group)
        val allowed = waiting("r1").let { r -> r.copy(actions = r.actions.map { it.copy(allowGuarded = true) }) }
        assertEquals(ReviewGroup.SINGLE, items(allowed).single().group)
    }

    @Test
    fun aMissingCodeIsSaid() {
        val items = RoutineReviewModel.items(listOf(waiting("r1")), { _, _ -> ReviewRead.GUARDED }, { false }, { _, _ -> true }) { it.orEmpty() }
        assertTrue(items.single().codeMissing)
        assertFalse(items(waiting("r1")).single().codeMissing)
    }

    @Test
    fun eachStarterNamesAllItsEvents() {
        val r = waiting("r1").copy(
            triggers = listOf(TriggerEvent.ENTER, TriggerEvent.EXIT).map { RoutineTrigger(TriggerKind.GEOFENCE, "1", it, name = "Home") },
        )
        assertEquals(listOf(TriggerEvent.ENTER, TriggerEvent.EXIT), RoutineReviewModel.starters(r).single().second)
    }

    @Test
    fun nothingPreselected() {
        val items = items(waiting("r1"), waiting("r2"), routine("on"))
        assertEquals(listOf("r1", "r2"), items.map { it.routine.id })
        assertTrue(RoutineReviewModel.selected(items, emptyMap()).isEmpty())
        assertEquals(2, RoutineReviewModel.selected(items, RoutineReviewModel.all(items)).size)
        // a choice does not carry over to a routine that changed since
        assertTrue(RoutineReviewModel.selected(items, mapOf("r1" to "other")).isEmpty())
        assertTrue(RoutineReviewModel.yes(items).all { it.guarded.isEmpty() })
    }
}
