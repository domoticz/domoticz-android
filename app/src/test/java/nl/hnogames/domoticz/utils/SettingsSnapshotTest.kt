package nl.hnogames.domoticz.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSnapshotTest {
    private val base = mapOf<String, Any>(
        "darkTheme" to true,
        "show_nav_items" to setOf("Dashboard", "Switches"),
        "startup_nav" to "Dashboard",
        "displayLanguage" to "nl",
        "enableMultiServers" to false,
    )

    @Test
    fun identicalPrefs_doNotDiffer() {
        assertFalse(SettingsSnapshot.from(base).differsFrom(SettingsSnapshot.from(HashMap(base))))
        assertEquals(SettingsSnapshot.from(base), SettingsSnapshot.from(HashMap(base)))
    }

    @Test
    fun trackedChange_differs() {
        val a = SettingsSnapshot.from(base)
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("darkTheme" to false))))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("displayLanguage" to "de"))))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("startup_nav" to "Switches"))))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("enableMultiServers" to true))))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("show_nav_items" to setOf("Dashboard")))))
    }

    @Test
    fun setOrder_isIgnored() {
        val a = SettingsSnapshot.from(base + ("show_nav_items" to linkedSetOf("A", "B")))
        val b = SettingsSnapshot.from(base + ("show_nav_items" to linkedSetOf("B", "A")))
        assertFalse(a.differsFrom(b))
    }

    @Test
    fun untrackedKeys_areIgnored() {
        assertFalse(SettingsSnapshot.from(base).differsFrom(SettingsSnapshot.from(base + ("autorefresh" to true))))
    }

    @Test
    fun missingVsPresent_differs() {
        assertTrue(SettingsSnapshot.from(base).differsFrom(SettingsSnapshot.from(base - "displayLanguage")))
        assertFalse(SettingsSnapshot.from(null).differsFrom(SettingsSnapshot.from(emptyMap<String, Any>())))
    }
}
