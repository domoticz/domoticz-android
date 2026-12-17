package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetCommandRequestTest {
    @Test
    fun toggleAndStopAreParsed() {
        assertEquals(WidgetCommandRequest(7, WidgetCommandKind.TOGGLE), WidgetCommandRequest.parse(WidgetActionReceiver.ACTION_TOGGLE, 7))
        assertEquals(WidgetCommandRequest(7, WidgetCommandKind.STOP), WidgetCommandRequest.parse(WidgetActionReceiver.ACTION_BLIND_STOP, 7))
        assertEquals(WidgetCommandRequest(7, WidgetCommandKind.OPEN), WidgetCommandRequest.parse(WidgetActionReceiver.ACTION_BLIND_OPEN, 7))
        assertEquals(WidgetCommandRequest(7, WidgetCommandKind.CLOSE), WidgetCommandRequest.parse(WidgetActionReceiver.ACTION_BLIND_CLOSE, 7))
    }

    @Test
    fun onlyAToggleDependsOnTheCachedState() {
        assertEquals(listOf(true, false, false, false), WidgetCommandKind.values().map { it.dependsOnState })
    }

    @Test
    fun anythingElseIsIgnored() {
        assertNull(WidgetCommandRequest.parse(null, 7))
        assertNull(WidgetCommandRequest.parse("android.appwidget.action.APPWIDGET_UPDATE", 7))
        assertNull(WidgetCommandRequest.parse(WidgetActionReceiver.ACTION_TOGGLE, AppWidgetManager.INVALID_APPWIDGET_ID))
    }

    @Test
    fun actionStringsKeepTheirValuesForPlacedWidgets() {
        assertEquals("nl.hnogames.domoticz.widgets.ACTION_TOGGLE", WidgetActionReceiver.ACTION_TOGGLE)
        assertEquals("nl.hnogames.domoticz.widgets.ACTION_BLIND_STOP", WidgetActionReceiver.ACTION_BLIND_STOP)
    }
}
