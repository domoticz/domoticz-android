package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickGuardTest {
    private val timeout = 400L

    @Test
    fun aQuickTapClicks() = assertFalse(ClickGuard.suppressClick(false, 80, timeout))

    @Test
    fun aTapJustUnderTheTimeoutClicks() = assertFalse(ClickGuard.suppressClick(false, 399, timeout))

    @Test
    fun aHoldWithoutALongClickListenerDoesNotClick() = assertTrue(ClickGuard.suppressClick(false, 400, timeout))

    @Test
    fun afterTheLongPressFiredTheUpDoesNotClick() = assertTrue(ClickGuard.suppressClick(true, 10, timeout))
}
