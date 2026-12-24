package nl.hnogames.domoticz.utils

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

    private fun write(content: Any, stream: OutputStream?) =
        SettingsExport.write(content, { stream }, { removed++ })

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
    fun noStreamRemovesTheFile() {
        assertFalse(write(hashMapOf("key" to "x"), null))
        assertFalse(SettingsExport.write("x", { throw SecurityException() }, { removed++ }))
        assertEquals(2, removed)
    }
}
