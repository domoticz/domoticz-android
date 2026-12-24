package nl.hnogames.domoticz.triggers.routine

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutinePrefsAdapterTest {
    private class Stored : SharedPreferences {
        val map = HashMap<String, Any>()
        var commits = 0
        var succeed = true

        override fun getAll(): Map<String, *> = HashMap(map)
        override fun getString(key: String, defValue: String?) = map[key] as String? ?: defValue
        override fun contains(key: String) = key in map

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            val changes = ArrayList<() -> Unit>()
            override fun putString(key: String, value: String?) = apply { changes.add { map[key] = value!! } }
            override fun putBoolean(key: String, value: Boolean) = apply { changes.add { map[key] = value } }
            override fun remove(key: String) = apply { changes.add { map.remove(key) } }
            override fun commit(): Boolean {
                commits++
                changes.forEach { it() }
                return succeed
            }

            override fun apply() = error("only commit tells whether it was stored")
            override fun clear() = error("not used")
            override fun putStringSet(key: String, values: MutableSet<String>?) = error("not used")
            override fun putInt(key: String, value: Int) = error("not used")
            override fun putLong(key: String, value: Long) = error("not used")
            override fun putFloat(key: String, value: Float) = error("not used")
        }

        override fun getStringSet(key: String, defValues: MutableSet<String>?) = error("not used")
        override fun getInt(key: String, defValue: Int) = error("not used")
        override fun getLong(key: String, defValue: Long) = error("not used")
        override fun getFloat(key: String, defValue: Float) = error("not used")
        override fun getBoolean(key: String, defValue: Boolean) = error("not used")
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) =
            error("not used")

        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) =
            error("not used")
    }

    private val stored = Stored()
    private val prefs = SharedRoutinePrefs(stored)

    @Test fun aWriteIsOneCommit() {
        stored.map["gone"] = "x"
        assertTrue(prefs.commit(mapOf("a" to "1"), setOf("flag"), setOf("gone")))
        assertEquals(mapOf("a" to "1", "flag" to true), prefs.all())
        assertEquals("1", prefs.getString("a"))
        assertNull(prefs.getString("gone"))
        assertEquals(1, stored.commits)
        assertTrue(prefs.commit(mapOf("b" to "2"), setOf("a")))
        assertEquals(mapOf("b" to "2", "flag" to true), prefs.all())
        assertEquals(2, stored.commits)
    }

    @Test fun aFailedCommitIsTold() {
        stored.succeed = false
        assertFalse(prefs.commit(mapOf("a" to "1")))
        assertFalse(prefs.commit(mapOf("a" to "1"), emptySet(), emptySet()))
    }
}
