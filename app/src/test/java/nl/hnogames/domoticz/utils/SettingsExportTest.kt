package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.triggers.routine.RoutineImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

class SettingsExportTest {
    private var removed = 0
    private var closed = false

    private fun failingAfter(bytes: Int) = object : OutputStream() {
        private var left = bytes
        override fun write(b: Int) {
            if (left-- <= 0) throw IOException("full")
        }

        override fun close() {
            closed = true
        }
    }

    private fun write(content: Any, stream: OutputStream?, size: Long? = 100) =
        SettingsExport.write(content, { stream }, { size }, { removed++ })

    @Test
    fun aWrittenExportCanBeReadAndStays() {
        val bytes = ByteArrayOutputStream()
        val settings = hashMapOf("enableSecurity" to true)
        assertTrue(write(settings, bytes))
        assertEquals(settings, SettingsImport.read(ByteArrayInputStream(bytes.toByteArray())))
        assertEquals(0, removed)
    }

    @Test
    fun aFailedWriteClosesTheStreamAndRemovesTheFile() {
        for (bytes in intArrayOf(0, 50)) {
            closed = false
            removed = 0
            assertFalse(write(hashMapOf("key" to "x".repeat(5000)), failingAfter(bytes)))
            assertTrue(closed)
            assertEquals(1, removed)
        }
    }

    @Test
    fun aStreamWhichDoesNotOpenKeepsAnOlderExport() {
        for (size in arrayOf(100L, null)) {
            assertFalse(write(hashMapOf("key" to "x"), null, size))
            assertFalse(SettingsExport.write("x", { throw SecurityException() }, { size }, { removed++ }))
        }
        assertFalse(SettingsExport.write("x", { null }, { throw SecurityException() }, { removed++ }))
        assertEquals(0, removed)
    }

    @Test
    fun aStreamWhichDoesNotOpenRemovesAnEmptyFile() {
        assertFalse(write(hashMapOf("key" to "x"), null, 0))
        assertFalse(SettingsExport.write("x", { throw SecurityException() }, { 0L }, { removed++ }))
        assertEquals(2, removed)
    }

    @Test
    fun contentWhichCannotBeSerializedNeverOpensTheFile() {
        var opened = 0
        assertFalse(SettingsExport.write(hashMapOf("key" to Any()), { opened++; null }, { 100L }, { removed++ }))
        assertEquals(0, opened)
        assertEquals(0, removed)
    }

    @Test
    fun theReceivedMessagesStayOnThePhone() {
        assertTrue(SettingsExport.isMessageHistory("receivedNotificationsLogv3"))
        assertTrue(SettingsExport.isMessageHistory("receivedNotifications"))
        assertFalse(SettingsExport.isMessageHistory("suppressNotifications"))
    }

    @Test
    fun onlyAnEmptyFileIsRemovedBeforeWriting() {
        SettingsExport.removeIfEmpty({ 1L }, { removed++ })
        SettingsExport.removeIfEmpty({ null }, { removed++ })
        assertEquals(0, removed)
        SettingsExport.removeIfEmpty({ 0L }, { removed++ })
        assertEquals(1, removed)
    }

    @Test
    fun noRepairsNoWifiMemory() {
        for (ownStarters in listOf(false, true)) {
            for (key in listOf(
                "routine_repairs", "routine_wifi_last", "routine_wifi_last_codes", "routine_register_places",
                "nfc_tags_unparsed_backup", "WIDGET1", "receivedNotifications",
            )) assertFalse(key, RoutineImport.exports(key, ownStarters))
            for (key in listOf("routines", "routine_codes", "nfc_tags", "triggers_server_scoped_migrated")) {
                assertTrue(key, RoutineImport.exports(key, ownStarters))
            }
        }
        assertTrue(RoutineImport.exports("lastWifiConnection", false))
        assertFalse(RoutineImport.exports("lastWifiConnection", true))
    }
}
