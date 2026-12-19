package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerSwitchRules
import nl.hnogames.domoticz.triggers.TriggerSwitchRules.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TriggerSwitchRulesTest {
    private fun v(k: TriggerKind, premium: Boolean = true, on: Boolean = true, perm: Boolean = true, nfc: Boolean = true) =
        TriggerSwitchRules.verdict(k, premium, on, perm, nfc)

    @Test fun premiumIsCheckedFirst() {
        for (k in TriggerKind.values()) assertEquals(Verdict.PREMIUM_REQUIRED, v(k, premium = false, perm = false, nfc = false))
    }

    @Test fun nfcNeedsHardwareOnEveryChange() {
        assertEquals(Verdict.NFC_UNSUPPORTED, v(TriggerKind.NFC, on = true, nfc = false))
        assertEquals(Verdict.NFC_UNSUPPORTED, v(TriggerKind.NFC, on = false, nfc = false))
        assertEquals(Verdict.ALLOW, v(TriggerKind.NFC, perm = false))
    }

    @Test fun permissionOnlyWhenTurningOn() {
        for (k in TriggerKind.values().filter { it != TriggerKind.NFC }) {
            assertEquals(Verdict.NEEDS_PERMISSION, v(k, on = true, perm = false))
            assertEquals(Verdict.ALLOW, v(k, on = false, perm = false))
            assertEquals(Verdict.ALLOW, v(k, on = true, perm = true))
        }
    }

    @Test fun prefKeysDidNotChange() {
        assertEquals("enableWifi", TriggerSwitchRules.prefKeyOf(Feature.WIFI_TRIGGER))
        assertEquals("enableBluetooth", TriggerSwitchRules.prefKeyOf(Feature.BLUETOOTH_TRIGGER))
        assertEquals("enableBeacon", TriggerSwitchRules.prefKeyOf(Feature.BEACON))
        assertEquals("enableQRCode", TriggerSwitchRules.prefKeyOf(Feature.QR_SCAN))
        assertEquals("enableSpeech", TriggerSwitchRules.prefKeyOf(Feature.SPEECH))
        assertEquals("enableNFC", TriggerSwitchRules.KEY_NFC)
        for (f in listOf(Feature.GEOFENCE, Feature.LOCAL_SSID, Feature.NOTIFICATIONS, Feature.LOCAL_NETWORK)) assertNull(TriggerSwitchRules.prefKeyOf(f))
    }

    @Test fun featuresPerKind() {
        assertNull(TriggerSwitchRules.featureOf(TriggerKind.NFC))
        assertEquals(Feature.QR_SCAN, TriggerSwitchRules.featureOf(TriggerKind.QR))
        assertEquals(Feature.WIFI_TRIGGER, TriggerSwitchRules.featureOf(TriggerKind.WIFI))
        assertEquals(Feature.BLUETOOTH_TRIGGER, TriggerSwitchRules.featureOf(TriggerKind.BLUETOOTH))
        assertEquals(Feature.BEACON, TriggerSwitchRules.featureOf(TriggerKind.BEACON))
        assertEquals(Feature.GEOFENCE, TriggerSwitchRules.featureOf(TriggerKind.GEOFENCE))
        assertEquals(Feature.SPEECH, TriggerSwitchRules.featureOf(TriggerKind.SPEECH))
    }
}
