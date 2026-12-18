package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetKindTest {
    @Test fun onlyGraphIsGraph() {
        assertTrue(WidgetKind.isGraph("graph"))
        assertFalse(WidgetKind.isGraph("device"))
        assertFalse(WidgetKind.isGraph(null))
        assertFalse(WidgetKind.isGraph("Graph"))
    }

    @Test fun kindStringsMatchTheStoredValues() {
        assertEquals("device", WidgetKind.DEVICE)
        assertEquals("graph", WidgetKind.GRAPH)
    }

    @Test fun idsOfBothProvidersAreMergedOnce() {
        assertArrayEquals(intArrayOf(1, 2, 5, 9), WidgetIds.merge(intArrayOf(9, 2), intArrayOf(5, 2, 1)))
        assertArrayEquals(intArrayOf(), WidgetIds.merge(intArrayOf(), intArrayOf()))
        assertArrayEquals(intArrayOf(4), WidgetIds.merge(intArrayOf(), intArrayOf(4)))
    }
}
