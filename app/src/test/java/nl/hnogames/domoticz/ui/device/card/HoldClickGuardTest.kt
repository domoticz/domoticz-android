package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldClickGuardTest {
    private val timeout = 400L

    @Test
    fun aQuickTapClicks() = assertFalse(HoldClickGuard.suppressClick(false, 80, timeout))

    @Test
    fun aTapJustUnderTheTimeoutClicks() = assertFalse(HoldClickGuard.suppressClick(false, 399, timeout))

    @Test
    fun aHoldWithoutALongClickListenerDoesNotClick() = assertTrue(HoldClickGuard.suppressClick(false, 400, timeout))

    @Test
    fun afterTheLongPressFiredTheUpDoesNotClick() = assertTrue(HoldClickGuard.suppressClick(true, 10, timeout))

    @Test
    fun aHoldLongerThanTheTimeoutDoesNotClick() = assertTrue(HoldClickGuard.suppressClick(false, 2000, timeout))

    @Test
    fun aFiredLongPressWithALongHoldDoesNotClick() = assertTrue(HoldClickGuard.suppressClick(true, 2000, timeout))
}
