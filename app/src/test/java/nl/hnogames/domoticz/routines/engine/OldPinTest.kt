package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.ui.routines.editor.EditorServer
import nl.hnogames.domoticz.widgets.WidgetConfigModel
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import nl.hnogames.domoticz.widgets.WidgetSelection
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Entries stored while two servers shared the id "x". */
class OldPinTest {
    private fun server(id: String, name: String, shared: String? = null, pin: String? = null) = ServerInfo().apply {
        serverUniqueId = id
        serverName = name
        setSharedIdentity(shared, pin)
    }

    @Test fun theSharedIdAloneNeverMatches() {
        val old = OldPin("x", "admin")
        assertTrue(old.means("x", "admin"))
        assertFalse(old.means("x", "guest"))
        assertFalse(old.means("x", null))
        assertFalse(old.means("y", "admin"))
        assertNull(OldPin.of(server("1", "admin")))
    }

    @Test fun aPinOfASharedIdDoesNotMoveToAServerRenamedToThatName() {
        val guest = server("new-guest", "guest", "x", "guest")
        val renamed = server("3", "admin")
        assertEquals(-1, ServerMatch.indexOf(listOf(guest, renamed), "x", "admin"))
        assertEquals(0, ServerMatch.indexOf(listOf(guest, renamed), "x", "guest"))
    }

    @Test fun theEditorFindsTheServerOfAnOldPin() {
        val server = EditorServer("new-admin", "boss", OldPin("x", "admin"))
        assertTrue(server.isMeantBy("x", "admin"))
        assertTrue(server.isMeantBy("new-admin", "boss"))
        assertFalse(server.isMeantBy("x", "guest"))
    }

    @Test fun aReconfiguredWidgetKeepsItsCustomValue() {
        val previous = WidgetEntity(1, 7, "Item", "Light/Switch", false, "auto", "auto", 0L, null, "50").apply {
            serverId = "x"
            serverName = "admin"
        }
        val pick = WidgetSelection(7, "Item", "Light/Switch", false, "new-admin", "admin", null, null)
        assertEquals("50", WidgetConfigModel.keptCustomValue(previous, pick, OldPin("x", "admin")))
        assertNull(WidgetConfigModel.keptCustomValue(previous, pick, OldPin("x", "guest")))
    }
}
