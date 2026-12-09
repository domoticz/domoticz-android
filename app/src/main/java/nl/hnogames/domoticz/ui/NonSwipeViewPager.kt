package nl.hnogames.domoticz.ui

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.viewpager.widget.ViewPager

/**
 * A [ViewPager] that does not swipe: horizontal drags belong to the cards (level drag), so the screens change only
 * through the bottom navigation, the top switcher or setCurrentItem. Page change callbacks still fire.
 */
class NonSwipeViewPager @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ViewPager(context, attrs) {
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean = false

    /** The left and right arrow keys no longer change the page; every other key behaves as before. */
    override fun executeKeyEvent(event: KeyEvent): Boolean =
        if (isArrowKey(event.keyCode)) false else super.executeKeyEvent(event)

    companion object {
        /** Whether the key is one of the left and right arrows ViewPager would turn into a page change. */
        @JvmStatic
        fun isArrowKey(keyCode: Int): Boolean = keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
    }
}
