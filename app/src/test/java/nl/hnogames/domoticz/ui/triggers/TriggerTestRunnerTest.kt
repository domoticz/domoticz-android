package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerRunId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TriggerTestRunnerTest {
    private fun beacon(major: Int, minor: Int) =
        TriggerDraft(TriggerKey("UUID-1", 0), runId = TriggerRunId.beacon("UUID-1", major, minor))

    @Test
    fun sameUuidBeaconsRecordUnderTheirOwnRunId() {
        val a = beacon(1, 2)
        val b = beacon(1, 3)
        assertNotEquals(TriggerTestRunner.entryId(a), TriggerTestRunner.entryId(b))
        assertEquals(a.runId, TriggerTestRunner.entryId(a))
        assertEquals(b.runId, TriggerTestRunner.entryId(b))
        assertEquals("UUID-1|1|2", TriggerTestRunner.entryId(a))
    }

    @Test
    fun otherKindsKeepKeyId() {
        assertEquals("04A10F", TriggerTestRunner.entryId(TriggerDraft(TriggerKey("04A10F", 0))))
    }
}
