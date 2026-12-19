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
            assertEquals("04A10F", NfcTagIntent.tagId(it, true, id))
        }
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
