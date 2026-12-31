package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.utils.UserSwitchRules.Step
import nl.hnogames.domoticzapi.Containers.ConfigInfo
import nl.hnogames.domoticzapi.Containers.UserInfo
import nl.hnogames.domoticzapi.Interfaces.PasswordCheckReceiver.Result
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.ObjectInputStream
import java.util.Base64

class StoredHashesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val hash = "5f4dcc3b5aa765d61d8327deb882cf99"

    /** A config file as the version before wrote it: one user, "tester", with the hash above. */
    private val oldFile = "rO0ABXNyAC1ubC5obm9nYW1lcy5kb21vdGljemFwaS5Db250YWluZXJzLkNvbmZpZ0luZm8Vz8AFV+XRlQIAFkQAGURlZ3JlZURheXNCYXNlVGVtcGVyYXR1cmVaAA9FbmFibGVUYWJDdXN0b21aABJFbmFibGVUYWJEYXNoYm9hcmRaABNFbmFibGVUYWJGbG9vcnBsYW5zWgAPRW5hYmxlVGFiTGlnaHRzWgAORW5hYmxlVGFiUHJveHlaAA9FbmFibGVUYWJTY2VuZXNaAA1FbmFibGVUYWJUZW1wWgAQRW5hYmxlVGFiVXRpbGl0eVoAEEVuYWJsZVRhYldlYXRoZXJJABVGaXZlTWludXRlSGlzdG9yeURheXNEAAhMYXRpdHVkZUQACUxvbmdpdHVkZVoAEVNob3dVcGRhdGVkRWZmZWN0RAAJVGVtcFNjYWxlRAAJV2luZFNjYWxlSgAMZGF0ZU9mQ29uZmlnTAANRGFzaGJvYXJkVHlwZXQAEkxqYXZhL2xhbmcvU3RyaW5nO0wACFRlbXBTaWducQB+AAFMAAhXaW5kU2lnbnEAfgABTAAIbGFuZ3VhZ2VxAH4AAUwABm1Vc2Vyc3QAFUxqYXZhL3V0aWwvQXJyYXlMaXN0O3hwAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABwdAABQ3QAA20vc3BzcgATamF2YS51dGlsLkFycmF5TGlzdHiB0h2Zx2GdAwABSQAEc2l6ZXhwAAAAAXcEAAAAAXNyACtubC5obm9nYW1lcy5kb21vdGljemFwaS5Db250YWluZXJzLlVzZXJJbmZvUk9US8O02pACAAVaAAdFbmFibGVkSQAGUmlnaHRzSQADaWR4TAAIUGFzc3dvcmRxAH4AAUwACFVzZXJuYW1lcQB+AAF4cAEAAAABAAAAA3QAIDVmNGRjYzNiNWFhNzY1ZDYxZDgzMjdkZWI4ODJjZjk5dAAGdGVzdGVyeA=="

    private val servers = """[{"REMOTE_SERVER_PASSWORD":"server-pw","configInfo":{"TempSign":"C",""" +
        """"mUsers":[{"Username":"tester","Password":"$hash","Rights":1}]}}]"""

    @Test
    fun storedServersLoseTheUsersHashesAndNothingElse() {
        for (key in listOf("remote_servers", "active_server")) {
            val clean = StoredHashes.strip(key, servers) as String
            assertFalse(hash in clean)
            assertTrue("server-pw" in clean)
            assertTrue("tester" in clean)
        }
        assertSame(servers, StoredHashes.strip("another", servers))
        val damaged = servers.dropLast(3)
        assertSame(damaged, StoredHashes.strip(damaged))
    }

    private fun File.holdsHash() = hash in readText(Charsets.ISO_8859_1)

    @Test
    fun oldConfigFilesAreWrittenAnewOnce() {
        val files = folder.newFolder("files")
        val marker = File(folder.root, "done")
        val old = File(files, "configInfo_1.ser").apply { writeBytes(Base64.getDecoder().decode(oldFile)) }
        val broken = File(files, "configInfo_2.ser").apply { writeText("cut $hash") }
        val other = File(files, "other").apply { writeText(hash) }

        StoredHashes.cleanConfigFiles(files, marker)

        assertFalse(old.holdsHash())
        val config = ObjectInputStream(old.inputStream()).use { it.readObject() as ConfigInfo }
        assertEquals("tester", config.users[0].username)
        assertFalse(broken.exists())
        assertTrue(other.holdsHash())
        assertTrue(marker.exists())
        assertEquals(setOf("configInfo_1.ser", "other"), files.list()!!.toSet())
    }

    @Test
    fun theFilesOfOldCachesGoAndNothingElse() {
        val files = folder.newFolder("old")
        val old = listOf(
            "ConfigInfo", "Cameras", "Dashboard", "Events", "Logs", "Plans", "Scenes", "Switches", "Temperatures",
            "UserVariables", "Utilities", "Weathers",
        ).map { File(files, "$it.txt").apply { writeText(hash) } }
        val kept = listOf("settings.txt", "other.txt", "ConfigInfo", "configInfo_1.ser").onEach {
            File(files, it).writeText(hash)
        }

        StoredHashes.deleteOldCaches(files)

        old.forEach { assertFalse(it.name, it.exists()) }
        assertEquals(kept.toSet(), files.list()!!.toSet())
    }

    /** Not behind a marker: test phones have the one of the config files already. */
    @Test
    fun theOldCachesGoAtEveryStart() {
        val app = File("src/main/java/nl/hnogames/domoticz/app/AppController.java").readText()
        val start = app.substringAfter("public void onCreate() {").substringBefore("public void HandleSubscriptions")
        assertTrue("StoredHashes.deleteOldCaches(getFilesDir());" in start)
    }

    @Test
    fun anImportedOrOldUserRowHasNoHash() {
        val user = UserInfo(JSONObject().put("Username", "tester").put("Password", hash))
        assertFalse(hash in com.google.gson.Gson().toJson(user))
    }

    @Test
    fun onlyARightPasswordOfAPageStillThereSwitches() {
        assertEquals(Step.SWITCH, UserSwitchRules.step(Result.CORRECT, true))
        assertEquals(Step.WRONG_PASSWORD, UserSwitchRules.step(Result.WRONG, true))
        assertEquals(Step.CANNOT_CHECK, UserSwitchRules.step(Result.UNREACHABLE, true))
        for (result in Result.values()) assertEquals(Step.NOTHING, UserSwitchRules.step(result, false))
    }
}
