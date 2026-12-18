package nl.hnogames.domoticz.ui.dialog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePickerMultiStateTest {
    private val rows = listOf(DevicePickerRow(1, "Lamp", "Light", 0), DevicePickerRow(2, "Fan", "Switch", 1))

    @Test fun startsLoadingWithStoredSelection() {
        val s = DevicePickerMultiState.start(listOf("1", "9", " "))
        assertTrue(s is DevicePickerMultiState.Loading)
        assertEquals(setOf("1", "9"), s.selected)
        assertTrue(DevicePickerMultiState.start(null).selected.isEmpty())
    }

    @Test fun confirmOnlyWhenLoaded() {
        val s = DevicePickerMultiState.start(listOf("1"))
        assertFalse(s.canConfirm)
        assertNull(s.result())
        assertFalse(s.offline("x").canConfirm)
        assertNull(s.offline("x").result())
        assertEquals(setOf("1"), s.loaded(rows).result())
    }

    @Test fun toggleFlipsWhenLoaded() {
        val s = DevicePickerMultiState.start(listOf("1")).loaded(rows)
        assertEquals(setOf("1", "2"), s.toggle(2).selected)
        assertEquals(emptySet<String>(), s.toggle(1).selected)
        assertTrue(s.isChecked(1))
        assertFalse(s.isChecked(2))
    }

    @Test fun toggleIgnoredWhileNotLoaded() {
        val loading = DevicePickerMultiState.start(listOf("1"))
        assertEquals(loading, loading.toggle(1))
        val offline = loading.offline(null)
        assertEquals(offline, offline.toggle(2))
    }

    @Test fun selectionNotInListIsKept() {
        val s = DevicePickerMultiState.start(listOf("1", "99")).loaded(rows).toggle(2).toggle(1)
        assertEquals(setOf("99", "2"), s.result())
    }

    @Test fun selectionSurvivesRetry() {
        val s = DevicePickerMultiState.start(listOf("1")).loaded(rows).toggle(2).offline("e").loading().loaded(rows)
        assertEquals(setOf("1", "2"), s.result())
    }
}
