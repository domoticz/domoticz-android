package nl.hnogames.domoticz.ui.filterbar

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilterStateViewModelTest {
    @Test
    fun defaultsToAll() {
        val vm = FilterStateViewModel(SavedStateHandle())
        assertEquals(FilterKey.DEVICE_ALL, vm.selected("Dashboard", FilterSet.DEVICE))
        assertNull(vm.selected("Weather", FilterSet.NONE))
    }

    @Test
    fun keptPerPage() {
        val vm = FilterStateViewModel(SavedStateHandle())
        vm.select("Dashboard", FilterKey.DEVICE_ON)
        vm.select("Logs", FilterKey.LOG_ERROR)
        assertEquals(FilterKey.DEVICE_ON, vm.selected("Dashboard", FilterSet.DEVICE))
        assertEquals(FilterKey.DEVICE_ALL, vm.selected("Switches", FilterSet.DEVICE))
        assertEquals(FilterKey.LOG_ERROR, vm.selected("Logs", FilterSet.LOG))
    }

    @Test
    fun restoredFromSavedValues() {
        val vm = FilterStateViewModel(SavedStateHandle(mapOf("filter:Plan" to "DEVICE_STATIC")))
        assertEquals(FilterKey.DEVICE_STATIC, vm.selected("Plan", FilterSet.DEVICE))
    }

    @Test
    fun scrollRoundTrip() {
        val vm = FilterStateViewModel(SavedStateHandle())
        assertNull(vm.scroll("Dashboard"))
        vm.saveScroll("Dashboard", 3, -12)
        assertArrayEquals(intArrayOf(3, -12), vm.scroll("Dashboard"))
    }
}
