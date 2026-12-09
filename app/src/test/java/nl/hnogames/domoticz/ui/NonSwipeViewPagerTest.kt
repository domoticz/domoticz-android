package nl.hnogames.domoticz.ui

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NonSwipeViewPagerTest {
    @Test
    fun onlyTheLeftAndRightArrowsAreSwallowed() {
        assertTrue(NonSwipeViewPager.isArrowKey(KeyEvent.KEYCODE_DPAD_LEFT))
        assertTrue(NonSwipeViewPager.isArrowKey(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertFalse(NonSwipeViewPager.isArrowKey(KeyEvent.KEYCODE_DPAD_UP))
        assertFalse(NonSwipeViewPager.isArrowKey(KeyEvent.KEYCODE_TAB))
    }
}
