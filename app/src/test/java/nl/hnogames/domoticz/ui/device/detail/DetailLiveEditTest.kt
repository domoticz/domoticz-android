package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceControl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailLiveEditTest {
    private var now = 1_000L
    private val edit = LiveEdit({ now }, holdMs = 2_000)

    @Test
    fun idleControlTakesTheModel() {
        assertFalse(edit.busy(false))
    }

    @Test
    fun theControlKeepsItsValueWhileTheThumbIsDownOrASendWaits() {
        edit.dragging = true
        assertTrue(edit.busy(false))
        edit.dragging = false
        assertTrue(edit.busy(true))
        assertFalse(edit.busy(false))
    }

    @Test
    fun theControlKeepsItsValueForAWhileAfterASend() {
        edit.sent()
        assertTrue(edit.busy(false))
        now += 1_999
        assertTrue(edit.busy(false))
        now += 1
        assertFalse(edit.busy(false))
    }

    @Test
    fun settledEndsTheHoldAtOnce() {
        edit.sent()
        edit.settled()
        assertFalse(edit.busy(false))
    }

    // region setpoint input and mode style

    @Test
    fun setpointInputFollowsEditableAndProtected() {
        fun input(model: nl.hnogames.domoticz.ui.device.DeviceUiModel) = SetpointInput.of(DetailSections.of(model), model)
        assertEquals(SetpointInput.LIVE, input(DetailFixtures.thermostat()))
        assertEquals(SetpointInput.CONFIRM, input(DetailFixtures.thermostat(protected = true)))
        assertEquals(SetpointInput.LIVE, input(DetailFixtures.evohomeZone()))
        assertEquals(SetpointInput.READ_ONLY, input(DetailFixtures.evohomeZone(protected = true)))
        // no setpoint control at all
        assertEquals(SetpointInput.READ_ONLY, input(DetailFixtures.toggle()))
    }

    @Test
    fun fewShortModesAreButtonsAndTheRestIsADropdown() {
        fun style(vararg modes: String) = ModeStyle.of(DeviceControl.ModeSelector(modes.toList(), null))
        assertEquals(DeviceControl.Selector.Style.SEGMENTED, style("Off", "Heat"))
        assertEquals(DeviceControl.Selector.Style.SEGMENTED, style("Off", "Heat", "Cool", "Auto"))
        // more than four
        assertEquals(DeviceControl.Selector.Style.DROPDOWN, style("A", "B", "C", "D", "E"))
        // four, but too wide for the sheet
        assertEquals(DeviceControl.Selector.Style.DROPDOWN, style("Away mode", "Economy mode", "Day off", "Custom"))
        assertEquals(DeviceControl.Selector.Style.DROPDOWN, style())
    }

    @Test
    fun theModeSelectorIsDrawnAsASelectorWithTheIndexAsLevel() {
        val selector = ModeStyle.asSelector(DeviceControl.ModeSelector(listOf("Off", "Heat"), 1))
        assertEquals(listOf("Off", "Heat"), selector.options.map { it.label })
        assertEquals(listOf(0, 1), selector.options.map { it.level })
        assertEquals(1, selector.selectedIndex)
    }

    // endregion
}
