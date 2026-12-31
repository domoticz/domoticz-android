package nl.hnogames.domoticz.utils

import android.content.SharedPreferences
import nl.hnogames.domoticz.routines.engine.ImportOutcome
import nl.hnogames.domoticz.routines.engine.RoutineImport
import nl.hnogames.domoticzapi.Utils.SessionUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sessions stay on the phone: not in an export, not from a file, and not with a server a file changes. */
class SettingsSessionTest {
    private class Prefs : SharedPreferences {
        val map = HashMap<String, Any?>()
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
            override fun commit(): Boolean { changes.forEach { it() }; return true }
            override fun apply() { commit() }
        }

        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }

    private fun server(name: String, url: String = "host", password: String = "pw") =
        """{"SERVER_UNIQUE_ID":"id-$name","SERVER_NAME":"$name","REMOTE_SERVER_URL":"$url",""" +
            """"REMOTE_SERVER_USERNAME":"u","REMOTE_SERVER_PASSWORD":"$password"}"""

    private fun list(vararg servers: String) = servers.joinToString(",", "[", "]")

    private fun keys(name: String?) = SessionUtil.sessionKeys(name?.let { SessionUtil.serverScope(it) })

    private fun device() = Prefs().apply {
        map["remote_servers"] = list(server("Home"), server("Office"))
        map["active_server"] = server("Home")
        for (name in listOf(null, "Home", "Office")) keys(name).forEach { map[it] = "mine" }
    }

    private fun import(prefs: Prefs, file: Map<String, Any>) =
        assertTrue(RoutineImport.apply(file, prefs, { { it.orEmpty() } }, ImportOutcome()))

    private fun kept(prefs: Prefs, name: String?) = keys(name).all { prefs.map[it] == "mine" }
    private fun gone(prefs: Prefs, name: String?) = keys(name).none { it in prefs.map }

    @Test fun sessionsAreNotExported() {
        for (key in keys(null) + keys("Home")) assertFalse(key, RoutineImport.exports(key))
        assertTrue(RoutineImport.exports("remote_servers"))
    }

    @Test fun theSessionsOfAnOldFileAreNotTakenOver() {
        val prefs = device()
        val file = (keys(null) + keys("Home")).associateWith { "theirs" }
        import(prefs, file)
        assertTrue(kept(prefs, null))
        assertTrue(kept(prefs, "Home"))
    }

    @Test fun theSameServersKeepTheirSessions() {
        val prefs = device()
        import(prefs, mapOf("remote_servers" to list(server("Home"), server("Office")), "active_server" to server("Home")))
        for (name in listOf(null, "Home", "Office")) assertTrue(kept(prefs, name))
    }

    @Test fun aServerWithAnotherAddressOrLoginLosesItsSession() {
        for (changed in listOf(server("Home", url = "other"), server("Home").replace("\"u\"", "\"other\""))) {
            val prefs = device()
            import(prefs, mapOf("remote_servers" to list(changed, server("Office")), "active_server" to changed))
            assertTrue(gone(prefs, null))
            assertTrue(gone(prefs, "Home"))
            assertTrue(kept(prefs, "Office"))
        }
    }

    @Test fun anotherActiveServerEndsOnlyTheUnscopedSession() {
        val prefs = device()
        import(prefs, mapOf("active_server" to server("Office")))
        assertTrue(gone(prefs, null))
        assertTrue(kept(prefs, "Home"))
        assertTrue(kept(prefs, "Office"))
    }

    @Test fun aPasswordOfAFileDoesNotReplaceTheOneOfTheSameServer() {
        val prefs = device()
        val changed = server("Home", password = "old")
        import(prefs, mapOf("remote_servers" to list(changed, server("Office")), "active_server" to changed))
        assertEquals(list(server("Home"), server("Office")), prefs.map["remote_servers"])
        for (name in listOf(null, "Home", "Office")) assertTrue(kept(prefs, name))
    }

    @Test fun aListThatCannotBeReadIsNotTaken() {
        val prefs = device()
        import(prefs, mapOf("remote_servers" to "damaged"))
        for (name in listOf(null, "Home", "Office")) assertTrue(kept(prefs, name))
        assertEquals(list(server("Home"), server("Office")), prefs.map["remote_servers"])
    }
}
