package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetCommandResultTest {
    @Test
    fun okInAnyCase() {
        assertEquals(WidgetCommandResult.OK, WidgetCommandResult.parse("""{"status":"OK","title":"SwitchLight"}"""))
        assertEquals(WidgetCommandResult.OK, WidgetCommandResult.parse("""{"status":"ok"}"""))
    }

    @Test
    fun errIsRejected() {
        assertEquals(WidgetCommandResult.REJECTED, WidgetCommandResult.parse("""{"status":"ERR"}"""))
        assertEquals(WidgetCommandResult.REJECTED, WidgetCommandResult.parse("""{"message":"x","status":"err"}"""))
    }

    @Test
    fun wrongCodeAndErrorAreRejected() {
        assertEquals(WidgetCommandResult.REJECTED, WidgetCommandResult.parse("""{"status":"ERROR","message":"WRONG CODE"}"""))
        assertEquals(WidgetCommandResult.REJECTED, WidgetCommandResult.parse("""{"status":"ERROR"}"""))
        assertEquals(WidgetCommandResult.REJECTED, WidgetCommandResult.parse("""{"status":"OK","message":"WRONG CODE"}"""))
    }

    @Test
    fun anythingElseIsUnknown() {
        assertEquals(WidgetCommandResult.UNKNOWN, WidgetCommandResult.parse(null))
        assertEquals(WidgetCommandResult.UNKNOWN, WidgetCommandResult.parse(""))
        assertEquals(WidgetCommandResult.UNKNOWN, WidgetCommandResult.parse("{}"))
        assertEquals(WidgetCommandResult.UNKNOWN, WidgetCommandResult.parse("not json"))
        assertEquals(WidgetCommandResult.UNKNOWN, WidgetCommandResult.parse("""{"status":"Failed"}"""))
    }
}
