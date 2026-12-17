package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetRecoveryTest {
    @Test
    fun rejectedKeepsTheNoticeWhenTheStateChanged() {
        assertEquals(RecoveryDraw.FRESH_WITH_NOTICE, WidgetRecovery.decide(true, before = false, fresh = true))
    }

    @Test
    fun rejectedKeepsTheNoticeWhenTheFetchedJsonDoesNotParse() {
        assertEquals(RecoveryDraw.PREVIOUS_WITH_NOTICE, WidgetRecovery.decide(true, before = false, fresh = null))
        assertEquals(RecoveryDraw.PREVIOUS_WITH_NOTICE, WidgetRecovery.decide(true, before = null, fresh = null))
    }

    @Test
    fun rejectedWithUnchangedStateKeepsTheNotice() {
        assertEquals(RecoveryDraw.FRESH_WITH_NOTICE, WidgetRecovery.decide(true, before = true, fresh = true))
    }

    @Test
    fun otherFailureKeepsTheNoticeOnlyWhileTheStateIsUnchanged() {
        assertEquals(RecoveryDraw.FRESH_WITH_NOTICE, WidgetRecovery.decide(false, before = true, fresh = true))
        assertEquals(RecoveryDraw.STORED, WidgetRecovery.decide(false, before = true, fresh = false))
        assertEquals(RecoveryDraw.STORED, WidgetRecovery.decide(false, before = true, fresh = null))
        assertEquals(RecoveryDraw.STORED, WidgetRecovery.decide(false, before = null, fresh = true))
    }
}
