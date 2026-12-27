package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class InstallCheckTest {
    private class Prefs : SensorPrefs {
        var value: String? = null
        var fails = false
        override fun get(key: String) = value
        override fun put(key: String, value: String): Boolean {
            if (fails) return false
            this.value = value
            return true
        }
    }

    private val prefs = Prefs()
    private val store = SensorStore(prefs)
    private val home = ServerInfo().apply {
        serverName = "Home"
        setServerUniqueId("h")
    }
    private var marks = 0
    private var marker = false
    private var pending = false
    private var markFails = false

    private fun check(marked: Boolean, updated: Boolean) = InstallCheck.check(
        store, marked, pending, updated,
        mark = {
            if (!markFails) {
                marks++
                marker = true
            }
            !markFails
        },
        markPending = {
            if (!markFails) pending = true
            !markFails
        },
        markDone = {
            marks++
            marker = true
            pending = false
            true
        },
    )

    private fun fill() {
        store.setOn(true)
        store.setServer("h", "Home")
        store.setChoice(PhoneSensor.CHARGER, true)
        store.setPhoneName("Old phone")
        store.installCode(Random(1))
        store.update(home, listOf(home)) { it.copy(hardwareName = "n", hardwareIdx = 1) }
    }

    @Test
    fun anUpdatedInstallKeepsItsData() {
        fill()
        val before = prefs.value
        assertTrue(check(marked = false, updated = true))
        assertEquals(before, prefs.value)
        assertEquals(1, marks)
    }

    @Test
    fun aMarkedInstallIsLeftAlone() {
        fill()
        val before = prefs.value
        assertTrue(check(marked = true, updated = false))
        assertEquals(before, prefs.value)
        assertEquals(0, marks)
    }

    @Test
    fun dataOnAFirstInstallCameFromElsewhere() {
        fill()
        assertTrue(check(marked = false, updated = false))
        val state = store.state()!!
        assertFalse(state.on)
        assertNull(state.installCode)
        assertNull(state.phoneName)
        assertNull(store.record(home, listOf(home))!!.hardwareIdx)
        assertTrue(state.chosen(PhoneSensor.CHARGER))
        assertNotNull(state.server)
        assertEquals(1, marks)
    }

    @Test
    fun aFirstInstallWithoutDataIsOnlyMarked() {
        assertTrue(check(marked = false, updated = false))
        assertNull(prefs.value)
        assertEquals(1, marks)
    }

    @Test
    fun nothingIsMarkedWhileTheDataCannotBeForgotten() {
        fill()
        prefs.fails = true
        assertFalse(check(marked = false, updated = false))
        assertFalse(marker)
    }

    @Test
    fun aForgetWhichDidNotHappenIsDoneAtTheNextStartAlsoAfterAnUpdate() {
        fill()
        prefs.fails = true
        check(marked = false, updated = false)
        assertTrue(pending)
        prefs.fails = false
        assertTrue(check(marked = false, updated = true))
        assertNull(store.state()!!.installCode)
        assertTrue(marker)
        assertFalse(pending)
    }

    @Test
    fun nothingIsForgottenWhileTheMarkerCannotBeWritten() {
        fill()
        val before = prefs.value
        markFails = true
        assertFalse(check(marked = false, updated = false))
        assertEquals(before, prefs.value)
    }
}
