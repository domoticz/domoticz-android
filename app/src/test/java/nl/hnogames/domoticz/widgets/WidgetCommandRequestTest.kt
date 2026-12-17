package nl.hnogames.domoticz.widgets

import android.appwidget.AppWidgetManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetCommandRequestTest {
    @Test
    fun toggleAndStopAreParsed() {
        assertEquals(WidgetCommandRequest(7, false), WidgetCommandRequest.parse(WidgetActionReceiver.ACTION_TOGGLE, 7))
        assertEquals(WidgetCommandRequest(7, true), WidgetCommandRequest.parse(WidgetActionReceiver.ACTION_BLIND_STOP, 7))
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
