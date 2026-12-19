package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerBannersTest {
    private val inUse = TriggerKindFacts(masterOn = true, hasEnabledEntries = true, permissionGranted = true)
    private val noPerm = inUse.copy(permissionGranted = false)

    private fun facts(
        kinds: Map<TriggerKind, TriggerKindFacts> = emptyMap(),
        nfc: Boolean = true, bt: Boolean = true, loc: Boolean = true, want: Boolean = false, denied: Boolean = false,
    ) = TriggerBannerFacts(kinds, nfc, bt, loc, want, denied)

    private fun types(f: TriggerBannerFacts) = TriggerBanners.pick(f).map { it.type }

    @Test fun nothingWrongNoBanner() {
        assertTrue(TriggerBanners.pick(facts(mapOf(TriggerKind.NFC to inUse, TriggerKind.WIFI to inUse))).isEmpty())
    }

    @Test fun permissionMissingFirstAndListsKinds() {
        val f = facts(mapOf(TriggerKind.GEOFENCE to noPerm, TriggerKind.WIFI to noPerm, TriggerKind.NFC to inUse), nfc = false, loc = false)
        val b = TriggerBanners.pick(f)
        assertEquals(TriggerBannerType.PERMISSION_MISSING, b[0].type)
        assertEquals(listOf(TriggerKind.WIFI, TriggerKind.GEOFENCE).sorted(), b[0].kinds.sorted())
        assertEquals(2, b.size)
    }

    @Test fun permissionNeedsMasterOnAndEnabledEntries() {
        assertTrue(types(facts(mapOf(TriggerKind.GEOFENCE to noPerm.copy(masterOn = false)))).isEmpty())
        assertTrue(types(facts(mapOf(TriggerKind.GEOFENCE to noPerm.copy(hasEnabledEntries = false)))).isEmpty())
    }

    @Test fun speechNeverGetsPermissionBanner() {
        assertTrue(types(facts(mapOf(TriggerKind.SPEECH to noPerm))).isEmpty())
    }

    @Test fun nfcOffOnlyWhenNfcInUse() {
        assertTrue(types(facts(mapOf(TriggerKind.QR to inUse), nfc = false)).isEmpty())
        assertTrue(types(facts(mapOf(TriggerKind.NFC to inUse.copy(hasEnabledEntries = false)), nfc = false)).isEmpty())
        assertEquals(listOf(TriggerBannerType.NFC_OFF), types(facts(mapOf(TriggerKind.NFC to inUse), nfc = false)))
    }

    @Test fun bluetoothOffForBluetoothOrBeacon() {
        for (k in listOf(TriggerKind.BLUETOOTH, TriggerKind.BEACON))
            assertEquals(listOf(TriggerBannerType.BLUETOOTH_OFF), types(facts(mapOf(k to inUse), bt = false)))
        assertTrue(types(facts(mapOf(TriggerKind.WIFI to inUse), bt = false)).isEmpty())
    }

    @Test fun locationOffForGeofenceWifiBeacon() {
        for (k in listOf(TriggerKind.GEOFENCE, TriggerKind.WIFI, TriggerKind.BEACON))
            assertEquals(listOf(TriggerBannerType.LOCATION_OFF), types(facts(mapOf(k to inUse), loc = false)))
        assertTrue(types(facts(mapOf(TriggerKind.NFC to inUse, TriggerKind.BLUETOOTH to inUse), loc = false)).isEmpty())
    }

    @Test fun notificationsOnlyWhenWantedAndDenied() {
        assertTrue(types(facts(want = true, denied = false)).isEmpty())
        assertTrue(types(facts(want = false, denied = true)).isEmpty())
        assertEquals(listOf(TriggerBannerType.NOTIFICATIONS_DENIED), types(facts(want = true, denied = true)))
    }

    @Test fun atMostTwoInPriorityOrder() {
        val f = facts(
            mapOf(TriggerKind.GEOFENCE to noPerm, TriggerKind.NFC to inUse, TriggerKind.BEACON to inUse),
            nfc = false, bt = false, loc = false, want = true, denied = true,
        )
        assertEquals(listOf(TriggerBannerType.PERMISSION_MISSING, TriggerBannerType.NFC_OFF), types(f))
    }

    @Test fun withoutPermissionProblemNextOnesFollowInOrder() {
        val f = facts(mapOf(TriggerKind.BEACON to inUse, TriggerKind.NFC to inUse), nfc = false, bt = false, loc = false, want = true, denied = true)
        assertEquals(listOf(TriggerBannerType.NFC_OFF, TriggerBannerType.BLUETOOTH_OFF), types(f))
    }
}
