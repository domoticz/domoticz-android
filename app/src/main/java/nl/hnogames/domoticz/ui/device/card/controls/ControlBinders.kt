package nl.hnogames.domoticz.ui.device.card.controls

import nl.hnogames.domoticz.ui.device.DeviceControl

/** The binder of each control type. A control without a binder renders nothing. */
object ControlBinders {
    /** The binder for [control], or null when the type is not rendered (yet). */
    @Suppress("UNCHECKED_CAST")
    @JvmStatic
    fun forControl(control: DeviceControl): ControlBinder<DeviceControl>? = when (control) {
        is DeviceControl.Activate -> ActivateBinder
        is DeviceControl.OnOff -> OnOffBinder
        is DeviceControl.Switch -> SwitchBinder
        is DeviceControl.Push -> PushBinder
        is DeviceControl.ColorSwatch -> ColorSwatchBinder
        is DeviceControl.SecurityArm -> SecurityArmBinder
        is DeviceControl.EvohomeMode -> EvohomeModeBinder
        is DeviceControl.Blinds -> BlindsBinder
        is DeviceControl.Selector ->
            if (control.style == DeviceControl.Selector.Style.SEGMENTED) SegmentedSelectorBinder else DropdownSelectorBinder
        else -> null
    } as ControlBinder<DeviceControl>?

    /**
     * Key that tells whether a view made for one control can show another: the control type, and for a selector
     * also its style, because the two styles are different widgets.
     */
    @JvmStatic
    fun kindOf(control: DeviceControl): Any =
        if (control is DeviceControl.Selector) control.style else control.javaClass
}
