package nl.hnogames.domoticz.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.ObjectOutputStream

class SettingsImportTest {
    private fun export(content: Any?): ByteArray {
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use { it.writeObject(content) }
        return bytes.toByteArray()
    }

    private fun read(bytes: ByteArray) = SettingsImport.read(ByteArrayInputStream(bytes))

    private fun refused(content: Any?) {
        assertThrows(IOException::class.java) { read(export(content)) }
    }

    @Test
    fun oldFormatMapWithoutServerListIsRead() {
        val settings = hashMapOf<String, Any>(
            "remote_server_url" to "example.invalid",
            "enableSecurity" to true,
            "count" to 3,
            "time" to 4L,
            "scale" to 1.5f,
            "items" to hashSetOf("a", "b"),
            "ordered" to linkedSetOf("c"),
        )
        assertEquals(settings, read(export(settings)))
    }

    @Test
    fun readableServerListsAreAccepted() {
        for (list in listOf("[]", """[{"SERVER_NAME":"home"}]""", """[5,{"SERVER_NAME":"home"}]"""))
            assertEquals(list, read(export(hashMapOf("remote_servers" to list)))["remote_servers"])
    }

    @Test
    fun brokenServerListIsRefused() {
        for (list in listOf("[{\"SERVER_NAME\":", "{}", "[5]", """[{"REMOTE_SERVER_URL":"x"}]"""))
            refused(hashMapOf("remote_servers" to list, "enableSecurity" to true))
        refused(hashMapOf("remote_servers" to 5))
        refused(hashMapOf("active_server" to true))
    }

    @Test
    fun foreignClassesAreRefused() {
        refused(hashMapOf("key" to java.util.Date(0)))
        refused(hashMapOf("key" to arrayListOf("a")))
        refused(java.util.TreeMap<String, String>())
    }

    @Test
    fun otherContentIsRefused() {
        refused("text")
        refused(null)
        refused(hashMapOf(1 to "a"))
        refused(hashMapOf("set" to hashSetOf(1)))
    }

    @Test
    fun tooLargeAFileIsRefused() {
        refused(hashMapOf("key" to "x".repeat(10 * 1024 * 1024)))
    }

    @Test
    fun tooDeeplyNestedAFileIsRefused() {
        var nested = hashMapOf<String, Any>()
        repeat(100_000) { nested = hashMapOf("k" to nested) }
        // writing it needs far more stack than a test thread has
        var bytes = ByteArray(0)
        Thread(null, { bytes = export(nested) }, "deep", 1L shl 29).apply {
            start()
            join()
        }
        assertThrows(IOException::class.java) { read(bytes) }
    }

    @Test
    fun cutOffAndForeignFilesAreRefused() {
        val whole = export(hashMapOf("enableSecurity" to true))
        assertThrows(IOException::class.java) { read(whole.copyOf(whole.size - 3)) }
        assertThrows(IOException::class.java) { read("not an export".toByteArray()) }
    }
}
