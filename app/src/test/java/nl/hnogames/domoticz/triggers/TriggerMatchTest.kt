package nl.hnogames.domoticz.triggers

import nl.hnogames.domoticz.containers.NFCInfo
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TriggerMatchTest {
    private fun tag(id: String?, on: Boolean) = NFCInfo().apply {
        this.id = id
        isEnabled = on
    }

    @Test
    fun nfc_anEarlierSwitchedOffEntryDoesNotBlockALaterOne() {
        val later = tag("04A1", true)
        assertSame(later, TriggerMatch.nfc(listOf(tag("04A1", false), later), "04A1"))
    }

    @Test
    fun nfc_entriesWithoutIdNeverMatch() {
        assertNull(TriggerMatch.nfc(listOf(tag(null, true)), "04A1"))
        assertNull(TriggerMatch.nfc(emptyList(), "04A1"))
    }
}
