package nl.hnogames.domoticz.routines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NfcTagIntentTest {
    private val id = byteArrayOf(0x04, 0xA1.toByte(), 0x0F)
    private val ndef = "android.nfc.action.NDEF_DISCOVERED"

    @Test
    fun systemActionsGiveUpperCaseHex() {
        listOf(ndef, "android.nfc.action.TECH_DISCOVERED", "android.nfc.action.TAG_DISCOVERED").forEach {
            assertEquals("04A10F", NfcTagIntent.tagId(it, true, id))
        }
    }

    @Test
    fun hexIsTheFormatOfTheOldTagScreenAndKeepsLeadingZeros() {
        val ids = listOf(byteArrayOf(0x00, 0x0A, 0xFF.toByte()), byteArrayOf(0x04, 0xA1.toByte(), 0x0F, 0x7F, 0x80.toByte()), byteArrayOf(1))
        for (b in ids) {
            assertEquals(nl.hnogames.domoticz.utils.UsefulBits.ByteArrayToHexString(b), NfcTagIntent.hex(b))
            assertEquals(NfcTagIntent.hex(b), NfcTagIntent.tagId(ndef, true, b))
        }
        assertEquals("000AFF", NfcTagIntent.hex(ids[0]))
        assertNull(NfcTagIntent.hex(null))
        assertNull(NfcTagIntent.hex(ByteArray(0)))
    }

    @Test
    fun tagWithoutIdGivesNoId() {
        assertNull(NfcTagIntent.tagId(ndef, true, null))
        assertNull(NfcTagIntent.tagId(ndef, true, ByteArray(0)))
    }

    @Test
    fun withoutTagThereIsNoId() {
        assertNull(NfcTagIntent.tagId(ndef, false, null))
        assertNull(NfcTagIntent.tagId(ndef, false, id))
        assertNull(NfcTagIntent.tagId("android.intent.action.MAIN", false, null))
    }

    @Test
    fun otherActionsAreIgnoredEvenWithATag() {
        assertNull(NfcTagIntent.tagId(null, true, id))
        assertNull(NfcTagIntent.tagId("android.intent.action.VIEW", true, id))
        assertNull(NfcTagIntent.tagId("android.nfc.action.TAG", true, id))
    }
}
