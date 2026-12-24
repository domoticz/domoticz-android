package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WidgetUpdateMarkTest {
    @Test
    fun onlyTheFirstUpdateAfterAnInstallIsMarked() {
        var seen = 0L
        fun first(installed: Long) = WidgetUpdateMark.isFirst(installed, { seen }) { seen = it }

        assertEquals(listOf(true, false, true, false), listOf(first(10), first(10), first(20), first(20)))
    }

    /** The callers are Android classes that cannot run here, so their source is read. */
    @Test
    fun theRedrawsAfterAnUpdateDrawTheCacheFirst() {
        fun source(path: String) = File("src/main/java/nl/hnogames/domoticz/$path").readText()

        assertTrue("WidgetRefresher.redraw(app, ids, pending::finish, null, true);" in source("service/UpdateReceiver.java"))
        for (widget in listOf("widgets/DomoticzWidget.kt", "widgets/GraphWidget.kt")) {
            val text = source(widget)
            assertTrue(widget, "val drawFirst = WidgetUpdateMark.firstSinceInstall(context, TAG)" in text)
            assertTrue(widget, "finisher(pending), drawFirst = drawFirst)" in text)
        }
    }
}
