package nl.hnogames.domoticz.ui.triggers

import org.junit.Assert.assertEquals
import org.junit.Test

class TriggerQrTest {
    @Test fun hexIdReadsBackAsText() {
        assertEquals("hello", TriggerQr.text("68656C6C6F"))
        assertEquals("hello", TriggerQr.text("68656c6c6f"))
    }

    @Test fun nonHexIsKept() {
        assertEquals("https://x.y", TriggerQr.text("https://x.y"))
        assertEquals("ABC", TriggerQr.text("ABC"))
        assertEquals("", TriggerQr.text(""))
        assertEquals("", TriggerQr.text(null))
    }

    @Test fun hexOfBinaryIsKept() {
        assertEquals("0001", TriggerQr.text("0001"))
    }
}
