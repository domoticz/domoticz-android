package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.KindSwitchRules
import nl.hnogames.domoticz.routines.KindSwitchRules.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KindSwitchRulesTest {
    private fun v(k: StarterKind, premium: Boolean = true, on: Boolean = true, perm: Boolean = true, nfc: Boolean = true) =
        KindSwitchRules.verdict(k, premium, on, perm, nfc)

    @Test fun premiumIsCheckedFirst() {
        for (k in StarterKind.values()) assertEquals(Verdict.PREMIUM_REQUIRED, v(k, premium = false, perm = false, nfc = false))
    }

    @Test fun turningOffAlwaysWorks() {
        for (k in StarterKind.values()) {
            assertEquals(Verdict.ALLOW, v(k, premium = false, on = false, perm = false, nfc = false))
        }
    }

    @Test fun nfcNeedsHardwareToTurnOn() {
        assertEquals(Verdict.NFC_UNSUPPORTED, v(StarterKind.NFC, on = true, nfc = false))
        assertEquals(Verdict.ALLOW, v(StarterKind.NFC, on = false, nfc = false))
        assertEquals(Verdict.ALLOW, v(StarterKind.NFC, perm = false))
    }

    @Test fun permissionOnlyWhenTurningOn() {
        for (k in StarterKind.values().filter { it != StarterKind.NFC }) {
            assertEquals(Verdict.NEEDS_PERMISSION, v(k, on = true, perm = false))
            assertEquals(Verdict.ALLOW, v(k, on = false, perm = false))
            assertEquals(Verdict.ALLOW, v(k, on = true, perm = true))
        }
    }

    @Test fun prefKeysDidNotChange() {
        assertEquals("enableWifi", KindSwitchRules.prefKeyOf(Feature.WIFI_TRIGGER))
        assertEquals("enableBluetooth", KindSwitchRules.prefKeyOf(Feature.BLUETOOTH_TRIGGER))
        assertEquals("enableBeacon", KindSwitchRules.prefKeyOf(Feature.BEACON))
        assertEquals("enableQRCode", KindSwitchRules.prefKeyOf(Feature.QR_SCAN))
        assertEquals("enableSpeech", KindSwitchRules.prefKeyOf(Feature.SPEECH))
        assertEquals("enableNFC", KindSwitchRules.KEY_NFC)
        for (f in listOf(Feature.GEOFENCE, Feature.LOCAL_SSID, Feature.NOTIFICATIONS, Feature.LOCAL_NETWORK)) assertNull(KindSwitchRules.prefKeyOf(f))
    }

    @Test fun featuresPerKind() {
        assertNull(KindSwitchRules.featureOf(StarterKind.NFC))
        assertEquals(Feature.QR_SCAN, KindSwitchRules.featureOf(StarterKind.QR))
        assertEquals(Feature.WIFI_TRIGGER, KindSwitchRules.featureOf(StarterKind.WIFI))
        assertEquals(Feature.BLUETOOTH_TRIGGER, KindSwitchRules.featureOf(StarterKind.BLUETOOTH))
        assertEquals(Feature.BEACON, KindSwitchRules.featureOf(StarterKind.BEACON))
        assertEquals(Feature.GEOFENCE, KindSwitchRules.featureOf(StarterKind.GEOFENCE))
        assertEquals(Feature.SPEECH, KindSwitchRules.featureOf(StarterKind.SPEECH))
    }
}
