package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerLastRun
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.ui.triggers.TriggerRowUi.Age
import nl.hnogames.domoticz.ui.triggers.TriggerRowUi.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerRowUiTest {
    private val now = 1_000_000_000_000L
    private fun run(agoMs: Long, outcome: TriggerOutcome = TriggerOutcome.SENT) = TriggerLastRun(now - agoMs, TriggerEvent.ENTER, outcome)
    private val min = 60_000L

    @Test fun serverLabelOnlyForMoreThanOneServer() {
        assertFalse(TriggerRowUi.showServerLabel(0))
        assertFalse(TriggerRowUi.showServerLabel(1))
        assertTrue(TriggerRowUi.showServerLabel(2))
        assertNull(TriggerRowUi.serverLabel("Home", 1))
        assertEquals("Home", TriggerRowUi.serverLabel("Home", 2))
        assertNull(TriggerRowUi.serverLabel(" ", 2))
        assertNull(TriggerRowUi.serverLabel(null, 3))
    }

    @Test fun noRunNoStatus() {
        assertNull(TriggerRowUi.status(null, now))
    }

    @Test fun buckets() {
        fun s(ago: Long) = TriggerRowUi.status(run(ago), now)!!
        assertEquals(Age.JUST_NOW, s(0).age)
        assertEquals(Age.JUST_NOW, s(59_999).age)
        assertEquals(Age.MINUTES, s(min).age)
        assertEquals(1, s(min).amount)
        assertEquals(59, s(59 * min + 59_000).amount)
        assertEquals(Age.HOURS, s(60 * min).age)
        assertEquals(1, s(60 * min).amount)
        assertEquals(23, s(23 * 60 * min + 59 * min).amount)
        assertEquals(Age.DAYS, s(24 * 60 * min).age)
        assertEquals(3, s(3 * 24 * 60 * min + 5).amount)
    }

    @Test fun futureRunCountsAsJustNow() {
        assertEquals(Age.JUST_NOW, TriggerRowUi.status(TriggerLastRun(now + 5 * min, TriggerEvent.FIRE, TriggerOutcome.SENT), now)!!.age)
    }

    @Test fun keepsEventAndOutcomeAndTone() {
        val st = TriggerRowUi.status(TriggerLastRun(now, TriggerEvent.DISCONNECT, TriggerOutcome.WRONG_CODE), now)!!
        assertEquals(TriggerEvent.DISCONNECT, st.event)
        assertEquals(TriggerOutcome.WRONG_CODE, st.outcome)
        assertEquals(Tone.ERROR, st.tone)
        assertEquals(Tone.OK, TriggerRowUi.status(run(0, TriggerOutcome.SENT), now)!!.tone)
        assertEquals(Tone.NEUTRAL, TriggerRowUi.status(run(0, TriggerOutcome.NOTHING_TO_SEND), now)!!.tone)
        for (o in listOf(TriggerOutcome.REJECTED, TriggerOutcome.FAILED, TriggerOutcome.SERVER_MISSING))
            assertEquals(Tone.ERROR, TriggerRowUi.status(run(0, o), now)!!.tone)
    }
}
