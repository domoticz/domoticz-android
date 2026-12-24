package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HubItemsTest {
    private val allKinds = StarterKind.values().toSet()

    @Test fun chipsAreAllPlusWiredKindsInOrder() {
        assertEquals(listOf(null, StarterKind.NFC, StarterKind.QR, StarterKind.WIFI, StarterKind.BLUETOOTH, StarterKind.BEACON, StarterKind.GEOFENCE, StarterKind.SPEECH), HubKinds.chips().map { it.kind })
        assertEquals(
            listOf(null, StarterKind.NFC, StarterKind.QR, StarterKind.WIFI, StarterKind.BLUETOOTH, StarterKind.BEACON, StarterKind.GEOFENCE, StarterKind.SPEECH),
            HubKinds.chips(allKinds).map { it.kind },
        )
        assertEquals(listOf(null), HubKinds.chips(emptySet()).map { it.kind })
    }

    @Test fun allKindsAreWiredInThisVersion() {
        assertEquals(setOf(StarterKind.NFC, StarterKind.QR, StarterKind.WIFI, StarterKind.BLUETOOTH, StarterKind.BEACON, StarterKind.GEOFENCE, StarterKind.SPEECH), HubKinds.WIRED)
    }

    @Test fun filterParsing() {
        assertEquals(StarterKind.QR, HubKinds.parseFilter("QR"))
        assertEquals(StarterKind.NFC, HubKinds.parseFilter("NFC"))
        assertEquals(StarterKind.WIFI, HubKinds.parseFilter("WIFI"))
        assertEquals(StarterKind.BLUETOOTH, HubKinds.parseFilter("BLUETOOTH"))
        assertEquals(StarterKind.BEACON, HubKinds.parseFilter("BEACON"))
        assertEquals(StarterKind.GEOFENCE, HubKinds.parseFilter("GEOFENCE"))
        assertEquals(StarterKind.SPEECH, HubKinds.parseFilter("SPEECH"))
        assertNull(HubKinds.parseFilter("nope"))
        assertNull(HubKinds.parseFilter(null))
        assertEquals(StarterKind.NFC, HubKinds.parseFilter("NFC", allKinds))
    }

    @Test fun sectionsFollowOrderAndSkipKindsThatAreOff() {
        val on = setOf(StarterKind.QR, StarterKind.NFC)
        val items = HubSections.build(null, { it in on }, 1, 0, allKinds)
        assertEquals(listOf("h:NFC", "h:QR"), items.map { it.key })
        assertEquals(HubItem.Header(StarterKind.QR, 0, true), items[1])
        val filtered = HubSections.build(StarterKind.QR, { it in on }, 1, 0, allKinds)
        assertEquals(listOf("h:QR"), filtered.map { it.key })
    }

    @Test fun unwiredKindsNeverShow() {
        val items = HubSections.build(null, { true }, 1, 0, setOf(StarterKind.QR))
        assertEquals(listOf("h:QR"), items.map { it.key })
    }

    @Test fun emptyStates() {
        val none = emptyList<HubItem>()
        assertEquals(HubEmpty.All, HubSections.emptyState(none, null))
        assertEquals(HubEmpty.Filtered(StarterKind.QR), HubSections.emptyState(none, StarterKind.QR))
    }

    @Test fun bannerFixes() {
        assertEquals(
            BannerFix.RequestPermission(Feature.QR_SCAN),
            BannerFix.of(StarterBanner(StarterBannerType.PERMISSION_MISSING, listOf(StarterKind.NFC, StarterKind.QR))),
        )
        assertNull(BannerFix.of(StarterBanner(StarterBannerType.PERMISSION_MISSING, listOf(StarterKind.NFC))))
        assertEquals(BannerFix.NfcSettings, BannerFix.of(StarterBanner(StarterBannerType.NFC_OFF)))
        assertEquals(BannerFix.BluetoothSettings, BannerFix.of(StarterBanner(StarterBannerType.BLUETOOTH_OFF)))
        assertEquals(BannerFix.LocationSettings, BannerFix.of(StarterBanner(StarterBannerType.LOCATION_OFF)))
        assertEquals(BannerFix.RequestNotifications, BannerFix.of(StarterBanner(StarterBannerType.NOTIFICATIONS_DENIED)))
    }

    @Test fun theVoiceRowsSitUnderTheVoiceHeader() {
        val on = setOf(StarterKind.QR, StarterKind.SPEECH)
        val items = HubSections.build(null, { it in on }, 1, 0, allKinds)
        assertEquals(listOf("h:QR", "h:SPEECH", "s:VOICE_TEMPLATES", "s:VOICE_HELP"), items.map { it.key })
        assertEquals(HubItem.Setting(HubSetting.VOICE_HELP), items[3])
        assertTrue(HubSections.build(StarterKind.SPEECH, { false }, 1, 0, allKinds).isEmpty())
        assertTrue(HubSections.build(null, { it == StarterKind.QR }, 1, 0, allKinds).none { it is HubItem.Setting })
    }

    @Test fun aKindThatIsOffAndUnusedShowsNothing() {
        assertTrue(HubSections.build(null, { false }, 1, 0, allKinds).isEmpty())
    }

    @Test fun voiceOnShowsHeaderAndHelpRow() {
        val items = HubSections.build(null, { it == StarterKind.SPEECH }, 1, 0, allKinds)
        assertEquals(listOf("h:SPEECH", "s:VOICE_TEMPLATES", "s:VOICE_HELP"), items.map { it.key })
        assertEquals(HubItem.Setting(HubSetting.VOICE_HELP), items[2])
    }

    @Test fun theCheckedStateIsPassedToTheTemplatesRowOnly() {
        for (on in listOf(true, false)) {
            val items = HubSections.build(
                null, { it == StarterKind.SPEECH }, 1, 0, allKinds,
                settingChecked = { if (it == HubSetting.VOICE_TEMPLATES) on else null },
            )
            assertEquals(HubItem.Setting(HubSetting.VOICE_TEMPLATES, on), items[1])
            assertEquals(HubItem.Setting(HubSetting.VOICE_HELP, null), items[2])
            assertEquals("s:VOICE_TEMPLATES", items[1].key)
        }
    }

    @Test fun aFilteredKindThatIsOnShowsItsHeader() {
        assertEquals(listOf("h:BEACON"), HubSections.build(StarterKind.BEACON, { true }, 1, 0, allKinds).map { it.key })
        assertTrue(HubSections.build(StarterKind.BEACON, { false }, 1, 0, allKinds).isEmpty())
    }

    @Test fun aHeaderOnlyListIsNotEmpty() {
        val items = HubSections.build(null, { it == StarterKind.WIFI }, 1, 0, allKinds)
        assertEquals(HubEmpty.None, HubSections.emptyState(items, null))
        assertEquals(HubEmpty.None, HubSections.emptyState(items, StarterKind.WIFI))
    }

    @Test fun aSettingRowIsNotACardForTheEmptyState() {
        assertEquals(HubEmpty.All, HubSections.emptyState(listOf(HubItem.Setting(HubSetting.VOICE_HELP)), null))
    }

    @Test fun everySettingBelongsToAWiredKind() {
        for (s in HubSetting.values()) assertTrue(s.kind in HubKinds.WIRED)
    }
}
