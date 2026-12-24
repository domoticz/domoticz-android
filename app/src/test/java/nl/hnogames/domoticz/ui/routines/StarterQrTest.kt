package nl.hnogames.domoticz.ui.routines

import org.junit.Assert.assertEquals
import org.junit.Test

class StarterQrTest {
    @Test fun hexIdReadsBackAsText() {
        assertEquals("hello", StarterQr.text("68656C6C6F"))
        assertEquals("hello", StarterQr.text("68656c6c6f"))
    }

    @Test fun nonHexIsKept() {
        assertEquals("https://x.y", StarterQr.text("https://x.y"))
        assertEquals("ABC", StarterQr.text("ABC"))
        assertEquals("", StarterQr.text(""))
        assertEquals("", StarterQr.text(null))
    }

    @Test fun hexOfBinaryIsKept() {
        assertEquals("0001", StarterQr.text("0001"))
    }

    private fun hex(t: String) = t.toByteArray(Charsets.UTF_8).joinToString("") { "%02X".format(it.toInt() and 0xff) }

    @Test fun bidiFormatCharactersAreDropped() {
        assertEquals("gpj.exe", StarterQr.text(hex("gp\u202Ej.exe")))
        assertEquals("abcd", StarterQr.text(hex("\u200Fa\u200Eb\u202Ac\u2066\u2069d")))
        assertEquals("ab", StarterQr.text(hex("a\u202Db")))
        assertEquals("ab", StarterQr.text(hex("a\u061Cb")))
    }
}
