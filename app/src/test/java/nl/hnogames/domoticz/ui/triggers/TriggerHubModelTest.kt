package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerHubModelTest {
    private val allKinds = TriggerKind.values().toSet()

    @Test fun chipsAreAllPlusWiredKindsInOrder() {
        assertEquals(listOf(null, TriggerKind.NFC, TriggerKind.QR, TriggerKind.WIFI, TriggerKind.BLUETOOTH, TriggerKind.BEACON, TriggerKind.GEOFENCE, TriggerKind.SPEECH), TriggerHubKinds.chips().map { it.kind })
        assertEquals(
            listOf(null, TriggerKind.NFC, TriggerKind.QR, TriggerKind.WIFI, TriggerKind.BLUETOOTH, TriggerKind.BEACON, TriggerKind.GEOFENCE, TriggerKind.SPEECH),
            TriggerHubKinds.chips(allKinds).map { it.kind },
        )
        assertEquals(listOf(null), TriggerHubKinds.chips(emptySet()).map { it.kind })
    }

    @Test fun allKindsAreWiredInThisVersion() {
        assertEquals(setOf(TriggerKind.NFC, TriggerKind.QR, TriggerKind.WIFI, TriggerKind.BLUETOOTH, TriggerKind.BEACON, TriggerKind.GEOFENCE, TriggerKind.SPEECH), TriggerHubKinds.WIRED)
    }

    @Test fun filterParsing() {
        assertEquals(TriggerKind.QR, TriggerHubKinds.parseFilter("QR"))
        assertEquals(TriggerKind.NFC, TriggerHubKinds.parseFilter("NFC"))
        assertEquals(TriggerKind.WIFI, TriggerHubKinds.parseFilter("WIFI"))
        assertEquals(TriggerKind.BLUETOOTH, TriggerHubKinds.parseFilter("BLUETOOTH"))
        assertEquals(TriggerKind.BEACON, TriggerHubKinds.parseFilter("BEACON"))
        assertEquals(TriggerKind.GEOFENCE, TriggerHubKinds.parseFilter("GEOFENCE"))
        assertEquals(TriggerKind.SPEECH, TriggerHubKinds.parseFilter("SPEECH"))
        assertNull(TriggerHubKinds.parseFilter("nope"))
        assertNull(TriggerHubKinds.parseFilter(null))
        assertEquals(TriggerKind.NFC, TriggerHubKinds.parseFilter("NFC", allKinds))
    }

    @Test fun aPlaceRunsUnderItsIdAsText() {
        // the last run of a place is stored under the same text the geofence service uses for its id
        val d = TriggerAccess.geofence.toDraft(nl.hnogames.domoticz.containers.LocationInfo(12, "Home", com.google.android.gms.maps.model.LatLng(1.0, 2.0), 250))
        assertEquals(java.lang.String.valueOf(12), d.runId)
    }

    @Test fun sectionsFollowOrderAndSkipKindsThatAreOff() {
        val on = setOf(TriggerKind.QR, TriggerKind.NFC)
        val items = TriggerHubSections.build(null, { it in on }, 1, 0, allKinds)
        assertEquals(listOf("h:NFC", "h:QR"), items.map { it.key })
        assertEquals(HubItem.Header(TriggerKind.QR, 0, true), items[1])
        val filtered = TriggerHubSections.build(TriggerKind.QR, { it in on }, 1, 0, allKinds)
        assertEquals(listOf("h:QR"), filtered.map { it.key })
    }

    @Test fun unwiredKindsNeverShow() {
        val items = TriggerHubSections.build(null, { true }, 1, 0, setOf(TriggerKind.QR))
        assertEquals(listOf("h:QR"), items.map { it.key })
    }

    @Test fun emptyStates() {
        val none = emptyList<HubItem>()
        assertEquals(HubEmpty.All, TriggerHubSections.emptyState(none, null))
        assertEquals(HubEmpty.Filtered(TriggerKind.QR), TriggerHubSections.emptyState(none, TriggerKind.QR))
    }

    @Test fun bannerFixes() {
        assertEquals(
            BannerFix.RequestPermission(Feature.QR_SCAN),
            BannerFix.of(TriggerBanner(TriggerBannerType.PERMISSION_MISSING, listOf(TriggerKind.NFC, TriggerKind.QR))),
        )
        assertNull(BannerFix.of(TriggerBanner(TriggerBannerType.PERMISSION_MISSING, listOf(TriggerKind.NFC))))
        assertEquals(BannerFix.NfcSettings, BannerFix.of(TriggerBanner(TriggerBannerType.NFC_OFF)))
        assertEquals(BannerFix.BluetoothSettings, BannerFix.of(TriggerBanner(TriggerBannerType.BLUETOOTH_OFF)))
        assertEquals(BannerFix.LocationSettings, BannerFix.of(TriggerBanner(TriggerBannerType.LOCATION_OFF)))
        assertEquals(BannerFix.RequestNotifications, BannerFix.of(TriggerBanner(TriggerBannerType.NOTIFICATIONS_DENIED)))
    }

    @Test fun theVoiceRowsSitUnderTheVoiceHeader() {
        val on = setOf(TriggerKind.QR, TriggerKind.SPEECH)
        val items = TriggerHubSections.build(null, { it in on }, 1, 0, allKinds)
        assertEquals(listOf("h:QR", "h:SPEECH", "s:VOICE_TEMPLATES", "s:VOICE_HELP"), items.map { it.key })
        assertEquals(HubItem.Setting(HubSetting.VOICE_HELP), items[3])
        assertTrue(TriggerHubSections.build(TriggerKind.SPEECH, { false }, 1, 0, allKinds).isEmpty())
        assertTrue(TriggerHubSections.build(null, { it == TriggerKind.QR }, 1, 0, allKinds).none { it is HubItem.Setting })
    }

    @Test fun aKindThatIsOffAndUnusedShowsNothing() {
        assertTrue(TriggerHubSections.build(null, { false }, 1, 0, allKinds).isEmpty())
    }

    @Test fun voiceOnShowsHeaderAndHelpRow() {
        val items = TriggerHubSections.build(null, { it == TriggerKind.SPEECH }, 1, 0, allKinds)
        assertEquals(listOf("h:SPEECH", "s:VOICE_TEMPLATES", "s:VOICE_HELP"), items.map { it.key })
        assertEquals(HubItem.Setting(HubSetting.VOICE_HELP), items[2])
    }

    @Test fun theCheckedStateIsPassedToTheTemplatesRowOnly() {
        for (on in listOf(true, false)) {
            val items = TriggerHubSections.build(
                null, { it == TriggerKind.SPEECH }, 1, 0, allKinds,
                settingChecked = { if (it == HubSetting.VOICE_TEMPLATES) on else null },
            )
            assertEquals(HubItem.Setting(HubSetting.VOICE_TEMPLATES, on), items[1])
            assertEquals(HubItem.Setting(HubSetting.VOICE_HELP, null), items[2])
            assertEquals("s:VOICE_TEMPLATES", items[1].key)
        }
    }

    @Test fun aFilteredKindThatIsOnShowsItsHeader() {
        assertEquals(listOf("h:BEACON"), TriggerHubSections.build(TriggerKind.BEACON, { true }, 1, 0, allKinds).map { it.key })
        assertTrue(TriggerHubSections.build(TriggerKind.BEACON, { false }, 1, 0, allKinds).isEmpty())
    }

    @Test fun aHeaderOnlyListIsNotEmpty() {
        val items = TriggerHubSections.build(null, { it == TriggerKind.WIFI }, 1, 0, allKinds)
        assertEquals(HubEmpty.None, TriggerHubSections.emptyState(items, null))
        assertEquals(HubEmpty.None, TriggerHubSections.emptyState(items, TriggerKind.WIFI))
    }

    @Test fun aSettingRowIsNotACardForTheEmptyState() {
        assertEquals(HubEmpty.All, TriggerHubSections.emptyState(listOf(HubItem.Setting(HubSetting.VOICE_HELP)), null))
    }

    @Test fun everySettingBelongsToAWiredKind() {
        for (s in HubSetting.values()) assertTrue(s.kind in TriggerHubKinds.WIRED)
    }
}
