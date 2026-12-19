package nl.hnogames.domoticz.ui.dialog

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DevicePickerMultiSavedSelectionTest {
    @Test
    fun argumentsArrayIsNotASelectionAndDoesNotCrash() {
        assertNull(savedSelection(arrayOf("1", "2")))
    }

    @Test
    fun missingValueGivesNull() {
        assertNull(savedSelection(null))
    }

    @Test
    fun savedListIsRead() {
        assertEquals(listOf("3", "4"), savedSelection(arrayListOf("3", "4")))
    }

    @Test
    fun emptySavedListStaysEmpty() {
        assertEquals(emptyList<String>(), savedSelection(ArrayList<String>()))
    }

    @Test
    fun viewModelKeyDiffersFromTheArgumentKey() {
        assertNotEquals(DevicePickerMultiFragment.ARG_SELECTED, DevicePickerMultiViewModel.KEY_SELECTED)
    }

    @Test
    fun fragmentArgumentsSeedingTheHandleGiveNoValueUnderTheViewModelKey() {
        // The fragment arguments seed the handle: "selected" holds a String[] there.
        val handle = SavedStateHandle(mapOf(DevicePickerMultiFragment.ARG_SELECTED to arrayOf("1")))
        assertNull(handle.get<Any>(DevicePickerMultiViewModel.KEY_SELECTED))
        assertNull(savedSelection(handle.get<Any>(DevicePickerMultiViewModel.KEY_SELECTED)))
        // Under the argument key it is a String[], which is not a selection list.
        assertNull(savedSelection(handle.get<Any>(DevicePickerMultiFragment.ARG_SELECTED)))
    }
}
