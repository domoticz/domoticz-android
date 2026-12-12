package nl.hnogames.domoticz.ui.dialog

import org.junit.Assert.assertEquals
import org.junit.Test

class DevicePickerFilterTest {
    private val rows = listOf(
        DevicePickerRow(1, "Living Lamp", "Light/Switch"),
        DevicePickerRow(12, "Kitchen light", "Light/Switch"),
        DevicePickerRow(25, "Scene Movie", "Scene"),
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
}
