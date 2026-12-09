package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceControl.Selector
import nl.hnogames.domoticz.ui.device.card.controls.ControlBinders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ControlBindersKindTest {
    private fun selector(style: Selector.Style) = Selector(listOf(Selector.Option("A", 0)), 0, style)

    @Test
    fun aViewIsReusedOnlyForTheSameControlType() {
        assertEquals(ControlBinders.kindOf(DeviceControl.Switch(true)), ControlBinders.kindOf(DeviceControl.Switch(false)))
        assertNotEquals(ControlBinders.kindOf(DeviceControl.Switch(true)), ControlBinders.kindOf(DeviceControl.Push(true)))
        assertEquals(ControlBinders.kindOf(DeviceControl.Push(true)), ControlBinders.kindOf(DeviceControl.Push(false)))
    }

    @Test
    fun selectorStylesAreDifferentWidgets() {
        assertNotEquals(ControlBinders.kindOf(selector(Selector.Style.SEGMENTED)), ControlBinders.kindOf(selector(Selector.Style.DROPDOWN)))
        assertEquals(ControlBinders.kindOf(selector(Selector.Style.DROPDOWN)), ControlBinders.kindOf(selector(Selector.Style.DROPDOWN)))
    }
}
