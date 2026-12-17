package nl.hnogames.domoticz.widgets

import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetNightSyncTest {
    private val night = Configuration.UI_MODE_NIGHT_YES
    private val day = Configuration.UI_MODE_NIGHT_NO

    @Test
    fun nightBitsIgnoreTheOtherUiModeBits() {
        assertEquals(night, WidgetNightSync.nightBits(night or Configuration.UI_MODE_TYPE_NORMAL))
        assertEquals(day, WidgetNightSync.nightBits(day or Configuration.UI_MODE_TYPE_CAR))
    }

    @Test
    fun aRedrawIsNeededOnlyWhenTheNightBitsDifferOrAreUnknown() {
        assertFalse(WidgetNightSync.needsRedraw(night, night))
        assertFalse(WidgetNightSync.needsRedraw(day, day))
        assertTrue(WidgetNightSync.needsRedraw(day, night))
        assertTrue(WidgetNightSync.needsRedraw(night, day))
        assertTrue(WidgetNightSync.needsRedraw(WidgetNightSync.UNKNOWN, day))
    }
}
