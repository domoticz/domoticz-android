package nl.hnogames.domoticz.triggers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NfcTagIntentTest {
    private val id = byteArrayOf(0x04, 0xA1.toByte(), 0x0F)
    private val ndef = "android.nfc.action.NDEF_DISCOVERED"

    @Test
    fun systemActionsGiveUpperCaseHex() {
        listOf(ndef, "android.nfc.action.TECH_DISCOVERED", "android.nfc.action.TAG_DISCOVERED").forEach {
            assertEquals("04A10F", NfcTagIntent.tagId(it, true, id, null))
        }
    }

    @Test
    fun fallsBackToExtraIdWhenTagHasNone() {
        assertEquals("04A10F", NfcTagIntent.tagId(ndef, true, null, id))
        assertEquals("04A10F", NfcTagIntent.tagId(ndef, true, ByteArray(0), id))
    }

    @Test
    fun tagIdWinsOverExtraId() {
        assertEquals("04A10F", NfcTagIntent.tagId(ndef, true, id, byteArrayOf(1, 2)))
    }

    @Test
    fun callerSuppliedIdAloneIsIgnored() {
        assertNull(NfcTagIntent.tagId(ndef, false, null, id))
        assertNull(NfcTagIntent.tagId("android.intent.action.MAIN", false, null, id))
    }

    @Test
    fun otherActionsAreIgnoredEvenWithATag() {
        assertNull(NfcTagIntent.tagId(null, true, id, id))
        assertNull(NfcTagIntent.tagId("android.intent.action.VIEW", true, id, id))
        assertNull(NfcTagIntent.tagId("android.nfc.action.TAG", true, id, id))
    }

    @Test
    fun noIdAtAll() {
        assertNull(NfcTagIntent.tagId(ndef, true, null, null))
        assertNull(NfcTagIntent.tagId(ndef, true, ByteArray(0), ByteArray(0)))
    }
}
