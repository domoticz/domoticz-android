package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceControl.Selector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Units are dp at density 1. A card column loses 32dp of padding, the icon cell with its gap is 56dp, the overflow button 48dp. */
class CardLayoutMathTest {
    private val cell = 56
    private val overflow = 48
    private val minName = CardLayoutMath.MIN_NAME_DP

    private fun inline(column: Int, controls: Int) =
        CardLayoutMath.controlsInline(column - 32, cell, controls, overflow, minName)

    // Activate button: about 92dp plus the 8dp gap; On/Off group: about 128dp plus the gap
    private val activate = 100
    private val onOff = 136

    @Test
    fun narrowColumnMovesControlsBelow() {
        assertFalse(inline(280, activate))
        assertFalse(inline(280, onOff))
    }

    @Test
    fun phoneColumnFitsTheActivateButtonButNotAWideGroup() {
        assertTrue(inline(360, activate))
        assertFalse(inline(360, onOff))
    }

    @Test
    fun wideColumnFitsBoth() {
        assertTrue(inline(600, activate))
        assertTrue(inline(600, onOff))
    }

    @Test
    fun largeControlsNeedMoreSpace() {
        // font scale 2.0 doubles the button width
        assertFalse(inline(600, 2 * onOff + 200))
        assertTrue(inline(600, 2 * onOff))
    }

    @Test
    fun exactlyTheMinimumNameWidthStillFits() {
        assertTrue(CardLayoutMath.controlsInline(300, 56, 76, 48, 120))
        assertFalse(CardLayoutMath.controlsInline(299, 56, 76, 48, 120))
    }

    // region placement

    private fun selector(style: Selector.Style) = Selector(listOf(Selector.Option("A", 0), Selector.Option("B", 10)), 0, style)

    private fun placement(vararg c: DeviceControl) = CardLayoutMath.placement(c.toList())

    @Test
    fun smallControlsAreMeasured() {
        for (c in listOf(
            DeviceControl.Activate, DeviceControl.OnOff, DeviceControl.Switch(true), DeviceControl.Push(true),
            DeviceControl.ColorSwatch(null), DeviceControl.SecurityArm(false), DeviceControl.EvohomeMode("Auto"),
            selector(Selector.Style.DROPDOWN)
        )) {
            assertEquals("$c", CardLayoutMath.Placement.MEASURED, placement(c))
        }
    }

    @Test
    fun blindsAndSegmentedSelectorsGoBelowOnPhones() {
        assertEquals(CardLayoutMath.Placement.BELOW_ON_PHONES, placement(DeviceControl.Blinds(true)))
        assertEquals(CardLayoutMath.Placement.BELOW_ON_PHONES, placement(selector(Selector.Style.SEGMENTED)))
        assertEquals(CardLayoutMath.Placement.BELOW_ON_PHONES, placement(DeviceControl.Switch(true), DeviceControl.Blinds(false)))
    }

    @Test
    fun noRenderedControlMeansNone() {
        assertEquals(CardLayoutMath.Placement.NONE, placement())
        assertEquals(CardLayoutMath.Placement.NONE, placement(DeviceControl.Setpoint(20.0, 0.5, null, null, null)))
        assertEquals(CardLayoutMath.Placement.NONE, placement(DeviceControl.ModeSelector(listOf("A"), 0)))
    }

    private fun inlineFor(p: CardLayoutMath.Placement, card: Int, controls: Int) =
        CardLayoutMath.wantsInline(p, card, CardLayoutMath.PHONE_MAX_WIDTH_DP, card - 32, cell, controls, overflow, minName)

    @Test
    fun noneIsNeverInline() {
        assertFalse(inlineFor(CardLayoutMath.Placement.NONE, 1000, 10))
    }

    @Test
    fun measuredFollowsTheFit() {
        assertTrue(inlineFor(CardLayoutMath.Placement.MEASURED, 360, activate))
        assertFalse(inlineFor(CardLayoutMath.Placement.MEASURED, 360, onOff))
    }

    @Test
    fun belowOnPhonesIsBelowEvenWhenItFits() {
        // 3 blind buttons of 48dp plus the gap fit a 599dp card, but it is still a phone
        assertFalse(inlineFor(CardLayoutMath.Placement.BELOW_ON_PHONES, 599, 152))
        assertTrue(inlineFor(CardLayoutMath.Placement.BELOW_ON_PHONES, 600, 152))
        assertFalse(inlineFor(CardLayoutMath.Placement.BELOW_ON_PHONES, 600, 600))
    }

    // endregion
}
