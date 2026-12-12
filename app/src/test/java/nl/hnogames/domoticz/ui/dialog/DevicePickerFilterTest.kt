package nl.hnogames.domoticz.ui.dialog

import org.junit.Assert.assertEquals
import org.junit.Test

class DevicePickerFilterTest {
    private val rows = listOf(
        DevicePickerRow(1, "Living Lamp", "Light/Switch", 0),
        DevicePickerRow(12, "Kitchen light", "Light/Switch", 1),
        DevicePickerRow(25, "Scene Movie", "Scene", 2),
    )

    @Test fun blankKeepsAll() {
        assertEquals(rows, DevicePickerFilter.filter(rows, ""))
        assertEquals(rows, DevicePickerFilter.filter(rows, "   "))
    }

    @Test fun nameIsCaseInsensitive() {
        assertEquals(listOf(rows[1]), DevicePickerFilter.filter(rows, "LIGHT"))
        assertEquals(listOf(rows[0]), DevicePickerFilter.filter(rows, "living"))
        assertEquals(listOf(rows[1]), DevicePickerFilter.filter(rows, "kitchen"))
    }

    @Test fun idxMatchesPrefix() {
        assertEquals(listOf(rows[0], rows[1]), DevicePickerFilter.filter(rows, "1"))
        assertEquals(listOf(rows[2]), DevicePickerFilter.filter(rows, "25"))
    }

    @Test fun noMatchIsEmpty() {
        assertEquals(emptyList<DevicePickerRow>(), DevicePickerFilter.filter(rows, "zzz"))
    }

    @Test fun sameIdxDifferentTypeBothSurviveInOrder() {
        val same = listOf(
            DevicePickerRow(5, "Scene Five", "Scene", 0),
            DevicePickerRow(5, "Lamp Five", "Light/Switch", 1),
        )
        assertEquals(same, DevicePickerFilter.filter(same, "5"))
        assertEquals(same, DevicePickerFilter.filter(same, "five"))
        assertEquals(listOf(same[1]), DevicePickerFilter.filter(same, "lamp"))
    }

    @Test fun resolveUsesPosNotIdx() {
        // a scene and a device share idx 5; the source list order is [device, scene]
        val source = listOf("device 5", "scene 5")
        val shown = listOf(
            DevicePickerRow(5, "Scene Five", "Scene", 1),
            DevicePickerRow(5, "Lamp Five", "Light/Switch", 0),
        )
        assertEquals("scene 5", DevicePickerFilter.resolve(shown, 0, source))
        assertEquals("device 5", DevicePickerFilter.resolve(shown, 1, source))
    }

    @Test fun resolveOutOfRangeIsNull() {
        val shown = listOf(DevicePickerRow(1, "A", "", 3))
        assertEquals(null, DevicePickerFilter.resolve(shown, 1, listOf("a")))
        assertEquals(null, DevicePickerFilter.resolve(shown, 0, listOf("a")))
    }
}
