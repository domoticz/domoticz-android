package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.ImportPlan
import nl.hnogames.domoticz.triggers.routine.ImportRefusal
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.servers
import nl.hnogames.domoticz.triggers.routine.RoutineImport
import nl.hnogames.domoticz.triggers.routine.RoutineJson
import nl.hnogames.domoticz.triggers.routine.RoutineList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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

    // what an import writes once routines own their starters

    private val tags = """[{"id":"04AB","name":"Door","switchIdx":7,"enabled":true}]"""
    private val oldFile: Map<String, Any?> = mapOf(
        "nfc_tags" to tags, "routine_claims" to "{\"version\":1,\"claims\":[]}", "lastWifiConnection" to "x",
        "triggers_server_scoped_migrated" to true, "routine_wifi_last" to "x", "routine_repairs" to "[]",
        "routine_register_places" to true, "remote_servers" to servers(), "darkTheme" to true,
    )

    private fun plan(file: Map<String, Any?>, device: Map<String, Any?> = emptyMap(), ownStarters: Boolean = true) =
        RoutineImport.plan(file, device, ownStarters) { { it.orEmpty() } }

    private fun written(file: Map<String, Any?>, device: Map<String, Any?> = emptyMap()) =
        (plan(file, device) as ImportPlan.Write).values

    private fun routines(values: Map<String, Any?>) =
        (RoutineJson.read(values["routines"] as String) as RoutineList.Ok).entries

    @Test
    fun listKeysNeverWritten() {
        val values = written(oldFile)
        assertEquals(1, routines(values).size)
        for (key in TriggerKind.values().map { it.prefKey } + listOf(
            "routine_claims", "lastWifiConnection", "triggers_server_scoped_migrated", "routine_wifi_last",
            "routine_register_places",
        )) assertFalse(key, key in values)
        // the items of the conversion are this device's own, not the file's
        assertTrue(values["routine_repairs"] != "[]")
        assertEquals(true, values["darkTheme"])
        // with the switch off a file is written as it is
        val today = (plan(oldFile, ownStarters = false) as ImportPlan.Write).values
        assertEquals(tags, today["nfc_tags"])
        assertEquals("x", today["lastWifiConnection"])
        assertEquals(true, today["triggers_server_scoped_migrated"])
    }

    @Test
    fun refusedWhileMigrationWaits() {
        for (kind in TriggerKind.values()) {
            val refused = plan(oldFile, mapOf(kind.prefKey to "[{}]"))
            assertEquals(ImportPlan.Refused(ImportRefusal.NOT_CONVERTED), refused)
        }
        assertTrue(plan(oldFile, mapOf("nfc_tags" to "[{}]"), ownStarters = false) is ImportPlan.Write)
        // an empty list is nothing to convert
        assertTrue(plan(oldFile, mapOf("nfc_tags" to "[]")) is ImportPlan.Write)
    }

    @Test
    fun aFileOfANewerVersionIsRefusedWhole() {
        val newer = oldFile + ("routines" to "{\"version\":99,\"routines\":[]}")
        assertEquals(ImportPlan.Refused(ImportRefusal.NEWER), plan(newer))
        assertEquals(ImportPlan.Refused(ImportRefusal.DEVICE_UNREADABLE), plan(oldFile, mapOf("routines" to "broken{")))
    }

    @Test
    fun oldFileTwiceAddsNothing() {
        val first = written(oldFile)
        val second = written(oldFile, first)
        assertEquals(first["routines"], second["routines"] ?: first["routines"])
    }

    @Test
    fun claimsInFileIgnored() {
        val routine = RoutineFixtures.routine("r1")
        val list = RoutineJson.write(listOf(RoutineEntry.Ready(routine)))
        val claims = "{\"version\":1,\"claims\":[{\"kind\":\"NFC\",\"source\":\"04AB\"}]}"
        val values = written(mapOf("routines" to list, "routine_claims" to claims))
        assertEquals(list, values["routines"])
        assertFalse("routine_claims" in values)
    }

    @Test
    fun lastWifiIgnored() {
        assertFalse("lastWifiConnection" in written(mapOf("lastWifiConnection" to "x")))
    }
}
