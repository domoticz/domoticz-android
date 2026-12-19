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

    private fun hex(t: String) = t.toByteArray(Charsets.UTF_8).joinToString("") { "%02X".format(it.toInt() and 0xff) }

    @Test fun bidiFormatCharactersAreDropped() {
        assertEquals("gpj.exe", TriggerQr.text(hex("gp\u202Ej.exe")))
        assertEquals("abcd", TriggerQr.text(hex("\u200Fa\u200Eb\u202Ac\u2066\u2069d")))
        assertEquals("ab", TriggerQr.text(hex("a\u202Db")))
        assertEquals("ab", TriggerQr.text(hex("a\u061Cb")))
    }
}
