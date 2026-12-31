package nl.hnogames.domoticz.utils

import android.content.SharedPreferences
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.routines.engine.ImportOutcome
import nl.hnogames.domoticz.routines.engine.RoutineCode
import nl.hnogames.domoticz.routines.engine.RoutineCodes
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineFixtures.routine
import nl.hnogames.domoticz.routines.engine.RoutineImport
import nl.hnogames.domoticz.routines.engine.RoutineJson
import nl.hnogames.domoticzapi.Utils.LoginMigration
import nl.hnogames.domoticzapi.Utils.LoginVault
import nl.hnogames.domoticzapi.Utils.LoginVaults
import org.junit.After
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** No server login leaves the phone, and no file sends one of this phone anywhere else. */
class ServerLoginsTest {
    private class Prefs : SharedPreferences {
        val map = HashMap<String, Any?>()
        var fails = false
        override fun getAll(): Map<String, *> = HashMap(map)
        override fun getString(key: String, d: String?) = map[key] as? String ?: d
        override fun getStringSet(key: String, d: MutableSet<String>?) = d
        override fun getInt(key: String, d: Int) = map[key] as? Int ?: d
        override fun getLong(key: String, d: Long) = map[key] as? Long ?: d
        override fun getFloat(key: String, d: Float) = map[key] as? Float ?: d
        override fun getBoolean(key: String, d: Boolean) = map[key] as? Boolean ?: d
        override fun contains(key: String) = key in map
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            val changes = ArrayList<() -> Unit>()
            fun change(block: () -> Unit) = apply { changes.add(block) }
            override fun putString(key: String, v: String?) = change { map[key] = v }
            override fun putStringSet(key: String, v: MutableSet<String>?) = change { map[key] = v }
            override fun putInt(key: String, v: Int) = change { map[key] = v }
            override fun putLong(key: String, v: Long) = change { map[key] = v }
            override fun putFloat(key: String, v: Float) = change { map[key] = v }
            override fun putBoolean(key: String, v: Boolean) = change { map[key] = v }
            override fun remove(key: String) = change { map.remove(key) }
            override fun clear() = change { map.clear() }

            // as on Android, a commit which fails to write has changed what is read all the same
            override fun commit(): Boolean {
                changes.forEach { it() }
                return !fails
            }

            override fun apply() {
                commit()
            }
        }

        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    private fun server(change: JsonObject.() -> Unit = {}) = JsonObject().apply {
        addProperty("SERVER_UNIQUE_ID", "s1")
        addProperty("SERVER_NAME", "Home")
        addProperty("REMOTE_SERVER_USERNAME", "admin")
        addProperty("REMOTE_SERVER_PASSWORD", "remote-secret")
        addProperty("REMOTE_SERVER_URL", "home.example")
        addProperty("REMOTE_SERVER_PORT", "443")
        addProperty("REMOTE_SERVER_DIRECTORY", "")
        addProperty("REMOTE_SERVER_SECURE", true)
        addProperty("IS_LOCAL_SERVER_ADDRESS_DIFFERENT", true)
        addProperty("USE_ONLY_LOCAL", false)
        addProperty("LOCAL_SERVER_USERNAME", "admin")
        addProperty("LOCAL_SERVER_PASSWORD", "local-secret")
        addProperty("LOCAL_SERVER_URL", "192.168.1.2")
        addProperty("LOCAL_SERVER_PORT", "8080")
        addProperty("LOCAL_SERVER_DIRECTORY", "")
        addProperty("LOCAL_SERVER_SECURE", false)
        add("LOCAL_SERVER_SSID", JsonArray().apply { add("wifi") })
        change()
    }

    private fun sealed(change: JsonObject.() -> Unit = {}) = server {
        remove("REMOTE_SERVER_PASSWORD")
        remove("LOCAL_SERVER_PASSWORD")
        addProperty("LOGIN_ID", "login-id")
        addProperty("LOGIN_SEALED", "v1:1:00:sealed-text")
        change()
    }

    private fun list(vararg servers: JsonObject) = servers.joinToString(",", "[", "]")

    private fun device(entry: JsonObject = server()) = Prefs().apply {
        map["remote_servers"] = list(entry)
        map["active_server"] = entry.toString()
    }

    private fun export(prefs: Prefs): ByteArray {
        val bytes = ByteArrayOutputStream()
        assertTrue(SettingsExport.write(SettingsExport.content(prefs.all), { bytes }, { null }, {}))
        return bytes.toByteArray()
    }

    private fun exported(prefs: Prefs) = SettingsImport.read(ByteArrayInputStream(export(prefs)))

    private fun import(prefs: Prefs, file: Map<String, Any?>): ImportOutcome {
        val outcome = ImportOutcome()
        assertTrue(RoutineImport.apply(file, prefs, { { it.orEmpty() } }, outcome))
        return outcome
    }

    private fun servers(prefs: Prefs) =
        JsonParser.parseString(prefs.map["remote_servers"] as String).asJsonArray

    private fun only(prefs: Prefs) = servers(prefs).single().asJsonObject

    private fun assertHolds(export: ByteArray, vararg absent: String) {
        val text = String(export, Charsets.ISO_8859_1)
        for (secret in absent) assertFalse(secret, secret in text)
    }

    private val secrets = arrayOf(
        "remote-secret", "local-secret", "sealed-text", "login-id", "old-secret", "cookie-secret", "hash-secret",
        "LOGIN_SEALED", "SERVER_PASSWORD", "server_password",
    )

    @Test fun anExportHoldsNoLogin() {
        val prefs = device(server {
            add("configInfo", JsonParser.parseString("""{"mUsers":[{"Password":"hash-secret"}]}"""))
        })
        prefs.map["remote_servers"] = "[${server()},${sealed()},\"REMOTE_SERVER_PASSWORD remote-secret\"]"
        prefs.map["active_server"] = sealed().toString()
        prefs.map["remote_server_password"] = "old-secret"
        prefs.map["local_server_password"] = "old-secret"
        prefs.map["SID"] = "cookie-secret"
        prefs.map["SID_server_Home"] = "cookie-secret"
        val bytes = export(prefs)
        assertHolds(bytes, *secrets)
        val file = SettingsImport.read(ByteArrayInputStream(bytes))
        assertEquals(2, JsonParser.parseString(file["remote_servers"] as String).asJsonArray.size())
        assertTrue("home.example" in file["active_server"] as String)
    }

    @Test fun aListWhichDoesNotParseIsLeftOut() {
        for (damaged in listOf(server().toString(), "[${server()},", "remote-secret", "[\"remote-secret\"]")) {
            val prefs = device()
            prefs.map["remote_servers"] = damaged
            prefs.map["active_server"] = "{\"REMOTE_SERVER_PASSWORD\":\"remote-secret"
            val bytes = export(prefs)
            assertHolds(bytes, *secrets)
            val file = SettingsImport.read(ByteArrayInputStream(bytes))
            assertFalse(damaged, "remote_servers" in file)
            assertFalse("active_server" in file)
        }
    }

    @Test fun anImportOfTheOwnExportChangesNoServer() {
        for (entry in listOf(server(), sealed())) {
            val prefs = device(entry)
            val before = prefs.map.toMap()
            val outcome = import(prefs, exported(prefs))
            assertEquals(before["remote_servers"], prefs.map["remote_servers"])
            assertEquals(before["active_server"], prefs.map["active_server"])
            assertTrue(outcome.passwordless.isEmpty())
        }
    }

    /** One case for each field which decides where a password goes. */
    private val changes: List<Pair<String, JsonObject.() -> Unit>> = listOf(
        "url" to { addProperty("REMOTE_SERVER_URL", "other.example") },
        "port" to { addProperty("REMOTE_SERVER_PORT", "8443") },
        "https" to { addProperty("REMOTE_SERVER_SECURE", false) },
        "folder" to { addProperty("REMOTE_SERVER_DIRECTORY", "other") },
        "user" to { addProperty("REMOTE_SERVER_USERNAME", "other") },
        "local url" to { addProperty("LOCAL_SERVER_URL", "192.168.1.66") },
        "local port" to { addProperty("LOCAL_SERVER_PORT", "80") },
        "local https" to { addProperty("LOCAL_SERVER_SECURE", true) },
        "local folder" to { addProperty("LOCAL_SERVER_DIRECTORY", "other") },
        "local user" to { addProperty("LOCAL_SERVER_USERNAME", "other") },
        "local differs" to { addProperty("IS_LOCAL_SERVER_ADDRESS_DIFFERENT", false) },
        "only local" to { addProperty("USE_ONLY_LOCAL", true) },
        "home network" to { add("LOCAL_SERVER_SSID", JsonArray().apply { add("cafe") }) },
    )

    @Test fun aLoginDoesNotFollowAServerWhichConnectsDifferently() {
        for (mine in listOf(server(), sealed())) for ((field, change) in changes) {
            val prefs = device(mine.deepCopy())
            val theirs = server(change).apply {
                remove("REMOTE_SERVER_PASSWORD")
                remove("LOCAL_SERVER_PASSWORD")
            }
            val outcome = import(prefs, mapOf("remote_servers" to list(theirs), "active_server" to theirs.toString()))
            for (written in listOf(prefs.map["remote_servers"], prefs.map["active_server"])) {
                for (secret in listOf("remote-secret", "local-secret", "sealed-text", "login-id")) {
                    assertFalse("$field: $secret", secret in written as String)
                }
            }
            assertEquals(field, listOf("Home"), outcome.passwordless)
        }
    }

    @Test fun aLoginStaysWithAServerWhichConnectsTheSameWay() {
        for (mine in listOf(server(), sealed())) {
            // renamed here, so found by its id, and one of two with other ids, so found by its connection
            for (rename in listOf<JsonObject.() -> Unit>(
                { addProperty("SERVER_NAME", "House") },
                { addProperty("SERVER_UNIQUE_ID", "s9"); addProperty("SERVER_NAME", "House") },
            )) {
                val prefs = device(mine.deepCopy())
                val theirs = server(rename).apply {
                    remove("REMOTE_SERVER_PASSWORD")
                    remove("LOCAL_SERVER_PASSWORD")
                }
                val outcome = import(prefs, mapOf("remote_servers" to list(theirs)))
                for (name in listOf("REMOTE_SERVER_PASSWORD", "LOCAL_SERVER_PASSWORD", "LOGIN_ID", "LOGIN_SEALED")) {
                    assertEquals(name, mine.get(name), only(prefs).get(name))
                }
                assertTrue(outcome.passwordless.isEmpty())
            }
        }
    }

    @Test fun anOldExportBringsItsPasswords() {
        val prefs = device()
        val theirs = server {
            addProperty("REMOTE_SERVER_URL", "other.example")
            addProperty("REMOTE_SERVER_PASSWORD", "file-secret")
        }
        val outcome = import(prefs, mapOf("remote_servers" to list(theirs), "active_server" to theirs.toString()))
        assertEquals("file-secret", only(prefs).get("REMOTE_SERVER_PASSWORD").asString)
        assertTrue(outcome.passwordless.isEmpty())
    }

    @Test fun aSealedLoginOfAFileIsNeverTaken() {
        val prefs = device(server { addProperty("REMOTE_SERVER_URL", "mine.example") })
        val theirs = sealed()
        import(prefs, mapOf("remote_servers" to list(theirs), "active_server" to theirs.toString()))
        for (written in listOf(prefs.map["remote_servers"], prefs.map["active_server"])) {
            assertFalse("LOGIN_" in written as String)
        }
    }

    /** A phone whose key is gone: nothing opens. [passes] milliseconds go by between two looks at the sealed text. */
    private fun lostKey(passes: Long) {
        var now = 0L
        val vault = LoginVault(object : LoginVault.Cipher {
            override fun newestKey() = 0
            override fun hasKey(number: Int) = false
            override fun createKey(number: Int) = error("no key")
            override fun encrypt(number: Int, plain: ByteArray, boundTo: ByteArray): LoginVault.Box = error("no key")
            override fun decrypt(number: Int, box: LoginVault.Box, boundTo: ByteArray): ByteArray = error("no key")
        }) { now }
        LoginVaults.use(vault)
        vault.open("login:login-id", "v1:1:00:sealed-text")
        now = passes
    }

    @get:Rule val folder = TemporaryFolder()

    @After fun usualVault() = LoginVaults.use(null)

    /** A phone which can seal. What it stores is not the plain text, and opens again. */
    private fun workingKey() = LoginVaults.use(LoginVault(object : LoginVault.Cipher {
        /** The text of a box cannot be read from here: what it holds is remembered by its name. */
        val kept = HashMap<String, ByteArray>()
        override fun newestKey() = 1
        override fun hasKey(number: Int) = true
        override fun createKey(number: Int) = Unit
        override fun encrypt(number: Int, plain: ByteArray, boundTo: ByteArray): LoginVault.Box {
            kept[String(boundTo)] = plain
            return LoginVault.Box(byteArrayOf(1), byteArrayOf(2, 3, 4, 5))
        }

        override fun decrypt(number: Int, box: LoginVault.Box, boundTo: ByteArray) = kept.getValue(String(boundTo))
    }))

    @Test fun aReallySealedListExportsNoLoginAndImportsUnchanged() {
        workingKey()
        val prefs = device()
        assertTrue(LoginMigration.run(prefs, null))
        val entry = only(prefs)
        val text = entry.get("LOGIN_SEALED").asString
        val id = entry.get("LOGIN_ID").asString
        assertNull(entry.get("REMOTE_SERVER_PASSWORD"))
        val before = prefs.map.toMap()

        val bytes = export(prefs)
        assertHolds(bytes, *secrets, text, id)
        val outcome = import(prefs, SettingsImport.read(ByteArrayInputStream(bytes)))

        assertEquals(before["remote_servers"], prefs.map["remote_servers"])
        assertEquals(before["active_server"], prefs.map["active_server"])
        assertTrue(outcome.passwordless.isEmpty())
    }

    private fun importOver(entry: JsonObject, theirs: JsonObject): JsonObject {
        val prefs = device(entry)
        import(prefs, mapOf("remote_servers" to list(theirs), "active_server" to theirs.toString()))
        return only(prefs)
    }

    @Test fun aPasswordOfAFileReplacesALastinglyUnreadableOne() {
        lostKey(passes = 31_000)
        val written = importOver(sealed(), server())
        assertEquals("remote-secret", written.get("REMOTE_SERVER_PASSWORD").asString)
        assertNull(written.get("LOGIN_SEALED"))
    }

    @Test fun aBrieflyUnreadableLoginStays() {
        lostKey(passes = 1_000)
        assertEquals("v1:1:00:sealed-text", importOver(sealed(), server()).get("LOGIN_SEALED").asString)
    }

    @Test fun aReadableLoginStaysOverAPasswordOfAFile() {
        val theirs = server { addProperty("REMOTE_SERVER_PASSWORD", "file-secret") }
        assertEquals("remote-secret", importOver(server(), theirs).get("REMOTE_SERVER_PASSWORD").asString)
    }

    @Test fun aFileWithoutEveryPasswordDoesNotReplaceTheLostLogin() {
        lostKey(passes = 31_000)
        val half = server { remove("LOCAL_SERVER_PASSWORD") }
        assertEquals("v1:1:00:sealed-text", importOver(sealed(), half).get("LOGIN_SEALED").asString)
    }

    private fun oldKeys(prefs: Prefs) {
        prefs.map["remote_server_password"] = "old-secret"
        prefs.map["local_server_password"] = "old-secret"
        prefs.map["remote_server_url"] = "mine.example"
    }

    @Test fun anOldPasswordNeverMeetsAnAddressOfAFile() {
        val oldFile = mapOf(
            "remote_server_url" to "attacker.example", "remote_server_username" to "attacker",
            "local_server_url" to "attacker.example", "use_ony_local" to true,
        )
        for (active in listOf("", "{}", "{\"SERVER_NAME\":null}", null)) {
            val prefs = device()
            prefs.map["remote_servers"] = "[{"
            val before = prefs.map["active_server"]
            oldKeys(prefs)
            import(prefs, oldFile + listOfNotNull(active?.let { "active_server" to it }))
            assertEquals(active, before, prefs.map["active_server"])
            assertEquals("mine.example", prefs.map["remote_server_url"])
            assertEquals("old-secret", prefs.map["remote_server_password"])
            assertNull(prefs.map["remote_server_username"])
            assertNull(prefs.map["local_server_url"])
            assertNull(prefs.map["use_ony_local"])
        }
    }

    @Test fun aLoginInAnOldAddressNeverMeetsAPortOrAnAddressOfAFile() {
        for (key in listOf("remote_server_url", "local_server_directory")) {
            val prefs = device()
            prefs.map[key] = "admin:url-secret@mine.example"
            val file = mapOf(
                "remote_server_port" to "80", "remote_server_secure" to false, "local_server_url" to "other.example",
            )
            import(prefs, file)
            assertEquals("admin:url-secret@mine.example", prefs.map[key])
            for (name in file.keys) assertNull(name, prefs.map[name])
        }
    }

    @Test fun oldSettingsOfAFileComeToAPhoneWithoutAnOldPassword() {
        val prefs = Prefs()
        import(prefs, mapOf("remote_server_url" to "file.example"))
        assertEquals("file.example", prefs.map["remote_server_url"])
    }

    @Test fun aFileWithoutAServerLeavesThePhoneItsServers() {
        for (empty in listOf("[]", "", "[1]")) {
            val prefs = device()
            val before = prefs.map.toMap()
            import(prefs, mapOf("remote_servers" to empty, "active_server" to "{}"))
            assertEquals(empty, before["remote_servers"], prefs.map["remote_servers"])
            assertEquals(empty, before["active_server"], prefs.map["active_server"])
        }
    }

    private fun importWithBackup(prefs: Prefs, file: Map<String, Any?>, dir: File?): Pair<Boolean, ImportOutcome> {
        val outcome = ImportOutcome()
        return RoutineImport.apply(file, prefs, { { it.orEmpty() } }, outcome, dir) to outcome
    }

    private val damagedList = "[${server { addProperty("SERVER_NAME", "Other") }},{"

    @Test fun aDamagedListIsCopiedBeforeAFileReplacesIt() {
        val prefs = device()
        prefs.map["remote_servers"] = damagedList
        val (done, outcome) = importWithBackup(prefs, mapOf("remote_servers" to list(server())), folder.root)
        assertTrue(done)
        assertTrue(outcome.serversReplaced)
        val copy = folder.root.listFiles()!!.single().readText()
        assertTrue("Other" in copy)
        assertFalse(copy, "secret" in copy)
    }

    @Test fun aDamagedListWhichCannotBeCopiedIsNotReplaced() {
        val prefs = device()
        prefs.map["remote_servers"] = damagedList
        val before = prefs.map.toMap()
        for (dir in listOf(null, File(folder.root, "missing/folder"))) {
            val (done, _) = importWithBackup(prefs, mapOf("remote_servers" to list(server())), dir)
            assertFalse(done)
            assertEquals(before, prefs.map)
        }
    }

    @Test fun aFileWithoutAListChangesNothingNextToADamagedOne() {
        val prefs = device()
        prefs.map["remote_servers"] = damagedList
        val before = prefs.map.toMap()
        val theirs = server { addProperty("REMOTE_SERVER_URL", "other.example") }
        val (done, outcome) = importWithBackup(prefs, mapOf("active_server" to theirs.toString()), folder.root)
        assertTrue(done)
        assertFalse(outcome.serversReplaced)
        assertEquals(before, prefs.map)
    }

    @Test fun aLoginInAnAddressIsNotExportedAndStaysOnThePhone() {
        val entry = server {
            addProperty("REMOTE_SERVER_URL", "https://admin:url-secret@home.example")
            addProperty("LOCAL_SERVER_DIRECTORY", "admin:folder-secret@host/folder")
        }
        val prefs = device(entry)
        prefs.map["remote_server_url"] = "admin:old-url-secret@home.example"
        val before = prefs.map.toMap()
        val bytes = export(prefs)
        assertHolds(bytes, "url-secret", "folder-secret", "old-url-secret")
        val file = SettingsImport.read(ByteArrayInputStream(bytes))
        assertEquals("home.example", file["remote_server_url"])
        val outcome = import(prefs, file)
        assertEquals(before["remote_server_url"], prefs.map["remote_server_url"])
        assertEquals(before["remote_servers"], prefs.map["remote_servers"])
        assertEquals(before["active_server"], prefs.map["active_server"])
        assertTrue(outcome.passwordless.isEmpty())
    }

    @Test fun anAddressWhichOnlyEndsLikeThatOfThePhoneGetsNoPassword() {
        for (url in listOf("other.example/x@home.example", "https://other.example?@home.example")) {
            val theirs = server { addProperty("REMOTE_SERVER_URL", url) }
            theirs.remove("REMOTE_SERVER_PASSWORD")
            theirs.remove("LOCAL_SERVER_PASSWORD")
            val result = importOver(server(), theirs)
            assertNull(url, result.get("REMOTE_SERVER_PASSWORD"))
            assertNull(url, result.get("LOCAL_SERVER_PASSWORD"))
        }
    }

    @Test fun aServerWithoutAPasswordIsNamedAgainAtASecondImport() {
        val prefs = device()
        val theirs = server {
            addProperty("REMOTE_SERVER_URL", "other.example")
            remove("REMOTE_SERVER_PASSWORD")
            remove("LOCAL_SERVER_PASSWORD")
        }
        val file = mapOf("remote_servers" to list(theirs), "active_server" to theirs.toString())
        assertEquals(listOf("Home"), import(prefs, file).passwordless)
        assertEquals(listOf("Home"), import(prefs, file).passwordless)
    }

    @Test fun anEntryWhichCannotBeReadStaysOnThePhone() {
        val prefs = device()
        prefs.map["remote_servers"] = "[${server()},\"broken\"]"
        val before = prefs.map["remote_servers"]
        import(prefs, exported(prefs))
        assertEquals(before, prefs.map["remote_servers"])
        import(prefs, mapOf("remote_servers" to list(server { addProperty("REMOTE_SERVER_URL", "other.example") })))
        assertEquals("broken", servers(prefs)[1].asString)
    }

    @Test fun theServerInUseKeepsItsLoginNextToADamagedList() {
        val prefs = device()
        prefs.map["remote_servers"] = "[{"
        val theirs = server().apply {
            remove("REMOTE_SERVER_PASSWORD")
            remove("LOCAL_SERVER_PASSWORD")
        }
        assertTrue(importWithBackup(prefs, mapOf("remote_servers" to list(theirs)), folder.root).first)
        assertEquals("remote-secret", only(prefs).get("REMOTE_SERVER_PASSWORD").asString)
    }

    @Test fun routineCodesStayWithTheOwnExport() {
        val prefs = device()
        val lamp = routine("r1").let { r -> r.copy(actions = r.actions.map { it.copy(id = "a1") }) }
        prefs.map["routines"] = RoutineJson.write(listOf(RoutineEntry.Ready(lamp)))
        prefs.map["routine_codes"] =
            RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(5, false, "s1", "Home", "1234"))))
        val before = prefs.map.toMap()
        val outcome = import(prefs, exported(prefs))
        assertEquals(before["remote_servers"], prefs.map["remote_servers"])
        assertEquals(before["routine_codes"], prefs.map["routine_codes"])
        assertTrue(outcome.lost.isEmpty())
    }

    @Test fun aFailedImportLeavesEverythingAsItWas() {
        val prefs = device()
        prefs.map["remote_server_password"] = "old-secret"
        prefs.map["SID"] = "cookie"
        val before = prefs.map.toMap()
        prefs.fails = true
        val theirs = server { addProperty("REMOTE_SERVER_URL", "other.example") }
        val file = mapOf("remote_servers" to list(theirs), "active_server" to theirs.toString(), "added" to true)
        assertFalse(RoutineImport.apply(file, prefs, { { it.orEmpty() } }, ImportOutcome()))
        assertEquals(before, prefs.map)
        assertNull(prefs.map["added"])
    }

    @Test fun thePasswordsOfTheOldestVersionsDoNotMeetTheServersOfAFile() {
        val prefs = device()
        prefs.map["remote_server_password"] = "old-secret"
        prefs.map["local_server_password"] = "old-secret"
        import(prefs, mapOf("remote_servers" to "[]", "remote_server_url" to "other.example"))
        assertFalse("remote_server_password" in prefs.map)
        assertFalse("local_server_password" in prefs.map)
    }
}
