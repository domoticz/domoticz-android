package nl.hnogames.domoticz.ui.triggers

import com.google.android.gms.maps.model.LatLng
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.speech.SpeechClaimKey
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerRunId
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** What each firing point hands the dispatcher must be the id the hub stores routines and claims under. */
class FiringKeyTest {
    private class Row(val kind: TriggerKind, val fired: String?, val stored: String?)

    @Test
    fun everyFiringPointUsesTheRunId() {
        val nfc = NFCInfo().apply { id = "04A1B2" }
        val qr = QRCodeInfo().apply { id = "Door Code" }
        val wifi = WifiInfo().apply { ssid = "Home Net" }
        val bluetooth = BluetoothInfo().apply { id = "aa:BB:cc:00:11:22" }
        val beacon = BeaconInfo().apply { id = "E2C56DB5"; major = 1; minor = 2 }
        val place = LocationInfo(7, "Home", LatLng(1.0, 2.0), 100)
        val phrase = SpeechInfo().apply { id = "Turn  on Lamp!" }
        val normalize = SpeechMatcher("", "", Locale.ENGLISH)::normalize

        val rows = listOf(
            // NFCServiceActivity
            Row(TriggerKind.NFC, nfc.id, TriggerAccess.nfc.runId(nfc)),
            // MainActivity
            Row(TriggerKind.QR, qr.id, TriggerAccess.qr.runId(qr)),
            // WifiReceiver
            Row(TriggerKind.WIFI, wifi.ssid, TriggerAccess.wifi.runId(wifi)),
            // BluetoothConnectionReceiver
            Row(TriggerKind.BLUETOOTH, bluetooth.id, TriggerAccess.bluetooth.runId(bluetooth)),
            // AppController
            Row(TriggerKind.BEACON, TriggerRunId.beacon(beacon.id, beacon.major, beacon.minor), TriggerAccess.beacon.runId(beacon)),
            // GeofenceTransitionsIntentService
            Row(TriggerKind.GEOFENCE, place.id.toString(), TriggerAccess.geofence.runId(place)),
            // SpeechViewModel
            Row(TriggerKind.SPEECH, SpeechClaimKey.of(phrase.id, normalize) { emptySet() }, TriggerAccess.speech(normalize).runId(phrase)),
        )

        assertEquals(TriggerKind.values().toSet(), rows.map { it.kind }.toSet())
        for (row in rows) assertEquals(row.kind.name, row.stored, row.fired)
        assertEquals("turn on lamp", rows.last().fired)
    }
}
