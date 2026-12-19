package nl.hnogames.domoticz.ui.dialog

import org.junit.Assert.assertEquals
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
}
