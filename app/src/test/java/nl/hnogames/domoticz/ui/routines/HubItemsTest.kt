package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.R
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

    private val kindKeys = listOf("t:KINDS", "h:NFC", "h:QR", "h:WIFI", "h:BLUETOOTH", "h:BEACON", "h:GEOFENCE")
    private val voiceKeys = listOf("t:VOICE", "h:SPEECH", "s:VOICE_TEMPLATES", "s:VOICE_HELP")

    @Test fun everyKindKeepsItsSectionOnOrOff() {
        for (on in listOf(true, false)) {
            val items = HubSections.build(null, { on }, 1, 0, allKinds)
            assertEquals(kindKeys + voiceKeys, items.map { it.key })
            assertTrue(items.filterIsInstance<HubItem.Header>().all { it.masterOn == on && it.count == 0 && it.available })
        }
    }

    @Test fun unwiredKindsNeverShow() {
        val items = HubSections.build(null, { true }, 1, 0, setOf(StarterKind.QR))
        assertEquals(listOf("t:KINDS", "h:QR"), items.map { it.key })
    }

    @Test fun aKindThePhoneCannotDoIsMarkedAndKeepsItsStoredChoice() {
        val items = HubSections.build(StarterKind.NFC, { true }, 1, 0, allKinds, available = { it != StarterKind.NFC })
        assertEquals(HubItem.Header(StarterKind.NFC, 0, true, false), items[1])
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

    @Test fun voiceHasItsOwnSectionAlsoWhenOff() {
        val items = HubSections.build(StarterKind.SPEECH, { false }, 1, 0, allKinds)
        assertEquals(voiceKeys, items.map { it.key })
        assertEquals(HubItem.Header(StarterKind.SPEECH, 0, false), items[1])
        assertTrue(HubSections.build(StarterKind.QR, { true }, 1, 0, allKinds).none { it is HubItem.Setting })
    }

    @Test fun theCheckedStateIsPassedToTheTemplatesRowOnly() {
        for (on in listOf(true, false)) {
            val items = HubSections.build(
                StarterKind.SPEECH, { true }, 1, 0, allKinds,
                settingChecked = { if (it == HubSetting.VOICE_TEMPLATES) on else null },
            )
            assertEquals(HubItem.Setting(HubSetting.VOICE_TEMPLATES, on), items[2])
            assertEquals(HubItem.Setting(HubSetting.VOICE_HELP, null), items[3])
        }
    }

    @Test fun theSwitchTextsSayWhatTheyControl() {
        for (kind in StarterKind.values()) {
            val extra = kind == StarterKind.QR || kind == StarterKind.SPEECH
            assertEquals(extra, StarterKindUi.note(kind) != null)
            assertEquals(!extra, StarterKindUi.masterLabel(kind) == R.string.starter_kind_master)
        }
    }

    @Test fun everySettingBelongsToAWiredKind() {
        for (s in HubSetting.values()) assertTrue(s.kind in HubKinds.WIRED)
    }

    @Test fun thePausedBannerIsTheFirstItemOfTheListAndScrollsWithIt() {
        val items = listOf<HubItem>(HubItem.RoutineHeader(0))
        assertEquals(listOf(HubItem.Paused) + items, HubSections.withPaused(items, true))
        assertEquals(items, HubSections.withPaused(items, false))
    }
}
