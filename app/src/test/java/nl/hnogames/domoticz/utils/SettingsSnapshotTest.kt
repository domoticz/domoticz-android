package nl.hnogames.domoticz.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSnapshotTest {
    private val base = mapOf<String, Any>(
        "com.ftinc.scoop.preference.FLAVOR_KEY" to 1,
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
        val a = SettingsSnapshot.from(base, false)
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("com.ftinc.scoop.preference.FLAVOR_KEY" to 2), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("com.ftinc.scoop.preference.DAY_NIGHT_KEY" to 2), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("remote_servers" to "[]"), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("active_server" to "b"), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("enableQRCode" to true), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("qr_codes" to "x"), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("enableSpeech" to true), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("speech_commands" to "x"), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("talkBack" to true), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("displayLanguage" to "de"), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("startup_nav" to "Switches"), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("enableMultiServers" to true), false)))
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("show_nav_items" to setOf("Dashboard")), false)))
    }

    @Test
    fun withRoutinesOfTheirOwn_theRoutinesCountAndTheListsDoNot() {
        val a = SettingsSnapshot.from(base, true)
        assertTrue(a.differsFrom(SettingsSnapshot.from(base + ("routines" to "[]"), true)))
        assertFalse(a.differsFrom(SettingsSnapshot.from(base + ("qr_codes" to "x"), true)))
        assertFalse(a.differsFrom(SettingsSnapshot.from(base + ("speech_commands" to "x"), true)))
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
