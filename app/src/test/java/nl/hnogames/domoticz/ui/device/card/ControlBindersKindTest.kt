package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceControl.Selector
import nl.hnogames.domoticz.ui.device.card.controls.ControlBinders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun everyControlTypeHasABinderExceptTheThermostatOnes() {
        val rendered = listOf(
            DeviceControl.Activate, DeviceControl.OnOff, DeviceControl.Switch(true), DeviceControl.Push(true), DeviceControl.Blinds(true),
            DeviceControl.ColorSwatch(null), DeviceControl.SecurityArm(true), DeviceControl.EvohomeMode("Auto")
        )
        for (c in rendered) assertNotNull("$c", ControlBinders.forControl(c))
        assertNull(ControlBinders.forControl(DeviceControl.Setpoint(20.0, 0.5, null, null, null)))
        assertNull(ControlBinders.forControl(DeviceControl.ModeSelector(listOf("A"), 0)))
    }
}
