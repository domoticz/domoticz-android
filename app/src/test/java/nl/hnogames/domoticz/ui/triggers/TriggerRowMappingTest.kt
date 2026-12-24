package nl.hnogames.domoticz.ui.triggers

import com.google.android.gms.maps.model.LatLng
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerRowMappingTest {
    private fun nfc(id: String?) = NFCInfo().apply {
        this.id = id; name = "Door"; switchIdx = 4; switchName = "Lamp"; switchPassword = "pw"; value = "L1"
        isEnabled = true; serverId = "s1"; serverName = "Home"
    }

    @Test fun nfcKeyAndDetail() {
        val d = TriggerAccess.nfc.toDraft(nfc("04:AA"))
        assertEquals(TriggerKey("04:AA", 0), d.key)
        assertEquals("04:AA", d.detail)
        assertEquals("Door", d.name)
        assertEquals(4, d.deviceIdx)
        assertEquals("Lamp", d.deviceName)
        assertEquals("pw", d.password)
        assertEquals("L1", d.value)
        assertTrue(d.enabled)
        assertEquals("s1", d.serverId)
        assertEquals("Home", d.serverName)
    }

    @Test fun qrKeyIsRawStringAndDetail() {
        val q = QRCodeInfo().apply { id = "https://x.y/?a=1 " }
        val d = TriggerAccess.qr.toDraft(q)
        assertEquals(TriggerKey("https://x.y/?a=1 ", 0), d.key)
        assertEquals("https://x.y/?a=1 ", d.detail)
    }

    @Test fun wifiKeyIsSsid() {
        val w = WifiInfo().apply { ssid = "MyNet" }
        val d = TriggerAccess.wifi.toDraft(w)
        assertEquals(TriggerKey("MyNet", 0), d.key)
        assertEquals("MyNet", d.detail)
    }

    @Test fun bluetoothDetailIsName() {
        val d = TriggerAccess.bluetooth.toDraft(BluetoothInfo().apply { id = "Car" })
        assertEquals("Car", d.detail)
        assertEquals(TriggerKey("Car", 0), d.key)
    }

    @Test fun beaconDetail() {
        val b = BeaconInfo().apply { id = "uuid-1"; major = 3; minor = 9 }
        assertEquals("uuid-1 · 3/9", TriggerAccess.beacon.toDraft(b).detail)
    }

    @Test fun geofenceKeyDetailAndOwnedFields() {
        val l = LocationInfo(12, "Home", LatLng(1.0, 2.0), 250)
        val d = TriggerAccess.geofence.toDraft(l)
        assertEquals(TriggerKey("12", 0), d.key)
        assertEquals("250 m", d.detail)
        assertEquals(250, d.radius)
        assertEquals(LatLng(1.0, 2.0), d.latLng)
        assertEquals("250 m · Main St 1", TriggerDetail.geofence(250, " Main St 1 "))
        assertEquals("250 m", TriggerDetail.geofence(250, " "))
    }

    @Test fun speechKeyIsNormalizedPhrase() {
        val a = TriggerAccess.speech()
        val s = SpeechInfo().apply { id = "  Lights   ON. " }
        assertEquals(TriggerKey("lights on", 0), a.toDraft(s).key)
    }

    @Test fun nullIdsAreAllowed() {
        val a = TriggerAccess.nfc
        val d = a.toDraft(nfc(null))
        assertEquals(TriggerKey(null, 0), d.key)
        assertEquals("", d.detail)
        assertEquals(listOf(TriggerKey(null, 0), TriggerKey(null, 1)), a.keys(listOf(nfc(null), nfc(null))))
    }

    @Test fun duplicateIdsGetOccurrenceIndex() {
        val a = TriggerAccess.nfc
        val list = listOf(nfc("a"), nfc("b"), nfc("a"), nfc("a"))
        assertEquals(listOf(TriggerKey("a", 0), TriggerKey("b", 0), TriggerKey("a", 1), TriggerKey("a", 2)), a.keys(list))
        assertEquals(listOf(0, 0, 1, 2), a.drafts(list).map { it.key.occurrence })
        assertEquals(3, a.indexOf(list, TriggerKey("a", 2)))
        assertEquals(-1, a.indexOf(list, TriggerKey("a", 3)))
    }

    @Test fun speechDuplicatesCollapseByNormalizedPhrase() {
        val a = TriggerAccess.speech()
        val list = listOf(SpeechInfo().apply { id = "Lights on" }, SpeechInfo().apply { id = "lights  on!" })
        assertEquals(listOf(TriggerKey("lights on", 0), TriggerKey("lights on", 1)), a.keys(list))
    }

    // ---- server state ----

    private fun server(name: String, id: String) = ServerInfo().apply {
        serverName = name; serverUniqueId = id; remoteServerUrl = "h"; remoteServerPort = "1"
    }

    private val home = server("Home", "id-home")
    private val office = server("Office", "id-office")
    private val servers = listOf(home, office)
    private fun draft(sid: String?, sname: String?, idx: Int = 3) = TriggerDraft(TriggerKey("k"), deviceIdx = idx, serverId = sid, serverName = sname)

    @Test fun serverStateActive() {
        val r = TriggerRow.of(draft("id-home", "Home"), servers, home)
        assertEquals(TriggerServerState.Active, r.serverState)
        assertTrue(r.canEnable)
    }

    @Test fun serverStateOther() {
        val r = TriggerRow.of(draft("id-office", "Office"), servers, home)
        assertEquals(TriggerServerState.Other("Office"), r.serverState)
        assertTrue(r.canEnable)
    }

    @Test fun serverStateMissing() {
        val r = TriggerRow.of(draft("gone", "Gone"), servers, home)
        assertEquals(TriggerServerState.Missing, r.serverState)
        assertFalse(r.canEnable)
    }

    @Test fun serverStateUnscopedFollowsActive() {
        val r = TriggerRow.of(draft(null, null), servers, home)
        assertEquals(TriggerServerState.UnscopedFollowsActive, r.serverState)
        assertTrue(r.canEnable)
    }

    @Test fun unscopedWithoutActiveIsMissing() {
        assertEquals(TriggerServerState.Missing, TriggerRow.of(draft(null, null), servers, null).serverState)
    }

    @Test fun canEnableNeedsDevice() {
        assertFalse(TriggerRow.of(draft("id-home", "Home", idx = 0), servers, home).canEnable)
    }
}
