package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterBannersTest {
    private val inUse = StarterKindFacts(masterOn = true, hasEnabledEntries = true, permissionGranted = true)
    private val noPerm = inUse.copy(permissionGranted = false)

    private fun facts(
        kinds: Map<StarterKind, StarterKindFacts> = emptyMap(),
        nfc: Boolean = true, bt: Boolean = true, loc: Boolean = true, want: Boolean = false, denied: Boolean = false,
    ) = StarterBannerFacts(kinds, nfc, bt, loc, want, denied)

    private fun types(f: StarterBannerFacts) = StarterBanners.pick(f).map { it.type }

    @Test fun nothingWrongNoBanner() {
        assertTrue(StarterBanners.pick(facts(mapOf(StarterKind.NFC to inUse, StarterKind.WIFI to inUse))).isEmpty())
    }

    @Test fun permissionMissingFirstAndListsKinds() {
        val f = facts(mapOf(StarterKind.GEOFENCE to noPerm, StarterKind.WIFI to noPerm, StarterKind.NFC to inUse), nfc = false, loc = false)
        val b = StarterBanners.pick(f)
        assertEquals(StarterBannerType.PERMISSION_MISSING, b[0].type)
        assertEquals(listOf(StarterKind.WIFI, StarterKind.GEOFENCE).sorted(), b[0].kinds.sorted())
        assertEquals(2, b.size)
    }

    @Test fun permissionNeedsMasterOnAndEnabledEntries() {
        assertTrue(types(facts(mapOf(StarterKind.GEOFENCE to noPerm.copy(masterOn = false)))).isEmpty())
        assertTrue(types(facts(mapOf(StarterKind.GEOFENCE to noPerm.copy(hasEnabledEntries = false)))).isEmpty())
    }

    @Test fun speechNeverGetsPermissionBanner() {
        assertTrue(types(facts(mapOf(StarterKind.SPEECH to noPerm))).isEmpty())
    }

    @Test fun nfcOffOnlyWhenNfcInUse() {
        assertTrue(types(facts(mapOf(StarterKind.QR to inUse), nfc = false)).isEmpty())
        assertTrue(types(facts(mapOf(StarterKind.NFC to inUse.copy(hasEnabledEntries = false)), nfc = false)).isEmpty())
        assertEquals(listOf(StarterBannerType.NFC_OFF), types(facts(mapOf(StarterKind.NFC to inUse), nfc = false)))
    }

    @Test fun bluetoothOffForBluetoothOrBeacon() {
        for (k in listOf(StarterKind.BLUETOOTH, StarterKind.BEACON))
            assertEquals(listOf(StarterBannerType.BLUETOOTH_OFF), types(facts(mapOf(k to inUse), bt = false)))
        assertTrue(types(facts(mapOf(StarterKind.WIFI to inUse), bt = false)).isEmpty())
    }

    @Test fun locationOffForGeofenceWifiBeacon() {
        for (k in listOf(StarterKind.GEOFENCE, StarterKind.WIFI, StarterKind.BEACON))
            assertEquals(listOf(StarterBannerType.LOCATION_OFF), types(facts(mapOf(k to inUse), loc = false)))
        assertTrue(types(facts(mapOf(StarterKind.NFC to inUse, StarterKind.BLUETOOTH to inUse), loc = false)).isEmpty())
    }

    @Test fun notificationsOnlyWhenWantedAndDenied() {
        assertTrue(types(facts(want = true, denied = false)).isEmpty())
        assertTrue(types(facts(want = false, denied = true)).isEmpty())
        assertEquals(listOf(StarterBannerType.NOTIFICATIONS_DENIED), types(facts(want = true, denied = true)))
    }

    @Test fun atMostTwoInPriorityOrder() {
        val f = facts(
            mapOf(StarterKind.GEOFENCE to noPerm, StarterKind.NFC to inUse, StarterKind.BEACON to inUse),
            nfc = false, bt = false, loc = false, want = true, denied = true,
        )
        assertEquals(listOf(StarterBannerType.PERMISSION_MISSING, StarterBannerType.NFC_OFF), types(f))
    }

    @Test fun withoutPermissionProblemNextOnesFollowInOrder() {
        val f = facts(mapOf(StarterKind.BEACON to inUse, StarterKind.NFC to inUse), nfc = false, bt = false, loc = false, want = true, denied = true)
        assertEquals(listOf(StarterBannerType.NFC_OFF, StarterBannerType.BLUETOOTH_OFF), types(f))
    }
}
