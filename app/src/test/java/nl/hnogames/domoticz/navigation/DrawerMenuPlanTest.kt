package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerMenuPlanTest {
    private fun e(id: Int) = NavEntry(id, "t$id", "f$id", 0)

    @Test
    fun orderRunsAcrossGroupsAndGroupIdsStartAtOne() {
        val plan = DrawerMenuPlan.plan(listOf(listOf(e(0), e(1), e(2)), listOf(e(3), e(4)), listOf(e(5), e(6))))
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), plan.map { it.order })
        assertEquals(listOf(1, 1, 1, 2, 2, 3, 3), plan.map { it.groupId })
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), plan.map { it.itemId })
    }

    @Test
    fun sortingByOrderKeepsGroupsContiguous() {
        val plan = DrawerMenuPlan.plan(listOf(listOf(e(7), e(8)), listOf(e(2)), listOf(e(5), e(1))))
        val sorted = plan.sortedBy { it.order }
        assertEquals(listOf(7, 8, 2, 5, 1), sorted.map { it.itemId })
        val groupChanges = sorted.zipWithNext().count { (a, b) -> a.groupId != b.groupId }
        assertEquals(2, groupChanges)
    }

    @Test
    fun emptyGroupsGiveEmptyPlan() {
        assertTrue(DrawerMenuPlan.plan(emptyList()).isEmpty())
    }
}
