package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceControl.Selector
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.card.controls.SelectorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectorStateTest {
    private val m = mapper()

    private fun selector(names: String, hidden: Boolean, level: Int) = m.fromDevice(device(switchTypeVal = 18) {
        put("LevelNames", names); put("LevelInt", level); put("LevelOffHidden", hidden)
    }).controls.single() as Selector

    @Test
    fun selectedOptionIsChecked() {
        val s = selector("Off|Low|Mid|High", hidden = false, level = 20)
        assertEquals(2, SelectorState.checkedIndex(s))
        assertEquals("Mid", SelectorState.selectedLabel(s))
    }

    @Test
    fun hiddenOffShiftsTheIndexButNotTheLevels() {
        // level 20 with Off hidden is the second shown option ("Mid" is list index 2)
        val s = selector("Off|Low|Mid|High", hidden = true, level = 20)
        assertEquals(1, SelectorState.checkedIndex(s))
        assertEquals("Mid", SelectorState.selectedLabel(s))
        assertEquals(20, s.options[1].level)
    }

    @Test
    fun noSelectionChecksNothing() {
        val s = selector("Off|Low|Mid|High", hidden = true, level = 0)
        assertNull(s.selectedIndex)
        assertNull(SelectorState.checkedIndex(s))
        assertNull(SelectorState.selectedLabel(s))
    }

    @Test
    fun outOfRangeSelectionChecksNothing() {
        val s = Selector(listOf(Selector.Option("A", 0)), 3, Selector.Style.SEGMENTED)
        assertNull(SelectorState.checkedIndex(s))
        assertNull(SelectorState.selectedLabel(s))
    }

    @Test
    fun buttonsAreKeptOnlyForTheSameLabels() {
        assertTrue(SelectorState.sameOptions(listOf("A", "B"), listOf("A", "B")))
        assertFalse(SelectorState.sameOptions(listOf("A", "B"), listOf("A", "C")))
        assertFalse(SelectorState.sameOptions(null, listOf("A")))
    }
}
