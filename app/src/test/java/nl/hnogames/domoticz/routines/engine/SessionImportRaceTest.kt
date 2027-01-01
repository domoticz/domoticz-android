package nl.hnogames.domoticz.routines.engine

import android.content.SharedPreferences
import nl.hnogames.domoticz.routines.engine.RoutineFixtures.server
import nl.hnogames.domoticz.routines.engine.RoutineFixtures.servers
import nl.hnogames.domoticzapi.Utils.LoginVault
import nl.hnogames.domoticzapi.Utils.LoginVaults
import nl.hnogames.domoticzapi.Utils.SessionUtil
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A cookie of the old server which is still being sealed when an import replaces the server. */
class SessionImportRaceTest {
    private val map = HashMap<String, Any?>()

    @Suppress("UNCHECKED_CAST")
    private val prefs = object : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = HashMap(map)
        override fun getString(key: String, def: String?) = map[key] as String? ?: def
        override fun getStringSet(key: String, def: MutableSet<String>?) = map[key] as MutableSet<String>? ?: def
        override fun getInt(key: String, def: Int) = map[key] as Int? ?: def
        override fun getLong(key: String, def: Long) = map[key] as Long? ?: def
        override fun getFloat(key: String, def: Float) = map[key] as Float? ?: def
        override fun getBoolean(key: String, def: Boolean) = map[key] as Boolean? ?: def
        override fun contains(key: String) = key in map
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val changes = LinkedHashMap<String, Any?>()
            private fun change(key: String, value: Any?) = apply { changes[key] = value }
            override fun putString(key: String, value: String?) = change(key, value)
            override fun putStringSet(key: String, values: MutableSet<String>?) = change(key, values)
            override fun putInt(key: String, value: Int) = change(key, value)
            override fun putLong(key: String, value: Long) = change(key, value)
            override fun putFloat(key: String, value: Float) = change(key, value)
            override fun putBoolean(key: String, value: Boolean) = change(key, value)
            override fun remove(key: String) = change(key, null)
            override fun clear() = apply { map.clear() }
            override fun commit(): Boolean {
                changes.forEach { (key, value) -> if (value == null) map.remove(key) else map[key] = value }
                return true
            }

            override fun apply() {
                commit()
            }
        }

        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) =
            Unit

        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) =
            Unit
    }

    /** Runs [onSeal] in place of the Keystore and then fails, so that the cookie is kept in clear text. */
    private class Keys(private val onSeal: () -> Unit) : LoginVault.Cipher {
        override fun newestKey() = 1
        override fun hasKey(number: Int) = true
        override fun createKey(number: Int) = Unit
        override fun encrypt(number: Int, plain: ByteArray, boundTo: ByteArray): LoginVault.Box {
            onSeal()
            error("no keys")
        }

        override fun decrypt(number: Int, box: LoginVault.Box, boundTo: ByteArray): ByteArray = error("no keys")
    }

    @After fun reset() = LoginVaults.use(null)

    @Test fun aCookieSealedDuringAnImportWhichReplacesItsServerIsDropped() {
        map["remote_servers"] = servers()
        var imported = false
        LoginVaults.use(LoginVault(Keys {
            imported = RoutineImport.apply(
                mapOf("remote_servers" to servers(server("other.example"))), prefs, { { it.orEmpty() } }, ImportOutcome(),
            )
        }))
        SessionUtil(prefs, null).putSessionCookie("DMZSID=abc")
        assertTrue(imported)
        assertFalse("SID" in map)
    }
}
