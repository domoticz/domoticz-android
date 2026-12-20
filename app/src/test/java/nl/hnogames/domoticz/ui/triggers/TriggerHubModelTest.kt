package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerLastRun
import nl.hnogames.domoticz.triggers.TriggerOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerHubModelTest {
    private fun row(id: String, occ: Int = 0, idx: Int = 0, server: String? = "S", level: String? = null) =
        TriggerRow(
            TriggerDraft(TriggerKey(id, occ), name = id, deviceIdx = idx, deviceName = if (idx > 0) "Lamp" else "", value = level, serverName = server),
            TriggerServerState.Active,
        )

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

    @Test fun everyKindHasATestEvent() {
        for (k in TriggerKind.values()) TriggerHubKinds.testEvent(k)
        assertEquals(TriggerEvent.FIRE, TriggerHubKinds.testEvent(TriggerKind.QR))
        assertEquals(TriggerEvent.ENTER, TriggerHubKinds.testEvent(TriggerKind.GEOFENCE))
    }

    @Test fun aPlaceRunsUnderItsIdAsText() {
        // the last run of a place is stored under the same text the geofence service uses for its id
        val d = TriggerAccess.geofence.toDraft(nl.hnogames.domoticz.containers.LocationInfo(12, "Home", com.google.android.gms.maps.model.LatLng(1.0, 2.0), 250))
        assertEquals(java.lang.String.valueOf(12), d.runId)
    }

    @Test fun sectionsFollowOrderAndSkipEmptyKinds() {
        val rows = mapOf(TriggerKind.QR to listOf(row("a"), row("b")), TriggerKind.NFC to listOf(row("n")))
        val items = TriggerHubSections.build(null, rows, { it in rows.keys }, 1, { _, _ -> null }, 0, allKinds)
        assertEquals(listOf("h:NFC", "c:NFC:n:0", "h:QR", "c:QR:a:0", "c:QR:b:0"), items.map { it.key })
        val filtered = TriggerHubSections.build(TriggerKind.QR, rows, { it in rows.keys }, 1, { _, _ -> null }, 0, allKinds)
        assertEquals(listOf("h:QR", "c:QR:a:0", "c:QR:b:0"), filtered.map { it.key })
        assertEquals(2, (filtered[0] as HubItem.Header).count)
    }

    @Test fun unwiredKindsNeverShow() {
        val rows = mapOf(TriggerKind.NFC to listOf(row("n")), TriggerKind.QR to listOf(row("q")))
        val items = TriggerHubSections.build(null, rows, { it in rows.keys }, 1, { _, _ -> null }, 0, setOf(TriggerKind.QR))
        assertEquals(listOf("h:QR", "c:QR:q:0"), items.map { it.key })
    }

    @Test fun duplicateIdsGetDistinctKeys() {
        val items = TriggerHubSections.build(null, mapOf(TriggerKind.QR to listOf(row("x", 0), row("x", 1))), { it == TriggerKind.QR }, 1, { _, _ -> null }, 0)
        assertEquals(listOf("h:QR", "c:QR:x:0", "c:QR:x:1"), items.map { it.key })
    }

    @Test fun masterOffDimsCardsAndMarksHeader() {
        val items = TriggerHubSections.build(null, mapOf(TriggerKind.QR to listOf(row("q"))), { false }, 1, { _, _ -> null }, 0)
        assertEquals(false, (items[0] as HubItem.Header).masterOn)
        assertTrue((items[1] as HubItem.Card).dimmed)
    }

    @Test fun serverLabelOnlyWithMoreThanOneServer() {
        val rows = mapOf(TriggerKind.QR to listOf(row("q", server = "Home")))
        assertNull((TriggerHubSections.build(null, rows, { it in rows.keys }, 1, { _, _ -> null }, 0)[1] as HubItem.Card).serverLabel)
        assertEquals("Home", (TriggerHubSections.build(null, rows, { it in rows.keys }, 2, { _, _ -> null }, 0)[1] as HubItem.Card).serverLabel)
    }

    @Test fun lastRunComesFromTheLogByKindAndId() {
        val run = TriggerLastRun(1_000, TriggerEvent.FIRE, TriggerOutcome.SENT)
        val items = TriggerHubSections.build(
            null, mapOf(TriggerKind.QR to listOf(row("q"), row("z"))), { it == TriggerKind.QR }, 1,
            { k, id -> if (k == TriggerKind.QR && id == "q") run else null }, 1_000,
        )
        assertEquals(TriggerRowUi.Age.JUST_NOW, (items[1] as HubItem.Card).status?.age)
        assertNull((items[2] as HubItem.Card).status)
    }

    @Test fun deviceLines() {
        assertEquals(DeviceLine.ChooseDevice, TriggerHubSections.deviceLine(row("a").draft))
        assertEquals(DeviceLine.Device(5, "Lamp", null), TriggerHubSections.deviceLine(row("a", idx = 5).draft))
        assertEquals(DeviceLine.Device(5, "Lamp", "Level 2"), TriggerHubSections.deviceLine(row("a", idx = 5, level = "Level 2").draft))
        assertEquals(DeviceLine.Device(5, "Lamp", null), TriggerHubSections.deviceLine(row("a", idx = 5, level = "").draft))
    }

    @Test fun emptyStates() {
        val none = emptyList<HubItem>()
        assertEquals(HubEmpty.All, TriggerHubSections.emptyState(none, null))
        assertEquals(HubEmpty.Filtered(TriggerKind.QR), TriggerHubSections.emptyState(none, TriggerKind.QR))
        val items = TriggerHubSections.build(null, mapOf(TriggerKind.QR to listOf(row("q"))), { it == TriggerKind.QR }, 1, { _, _ -> null }, 0)
        assertEquals(HubEmpty.None, TriggerHubSections.emptyState(items, null))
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

    @Test fun theVoiceHelpRowSitsBetweenTheVoiceHeaderAndItsCards() {
        val rows = mapOf(TriggerKind.QR to listOf(row("q")), TriggerKind.SPEECH to listOf(row("lights on"), row("good night")))
        val items = TriggerHubSections.build(null, rows, { it in rows.keys }, 1, { _, _ -> null }, 0, allKinds)
        assertEquals(listOf("h:QR", "c:QR:q:0", "h:SPEECH", "s:VOICE_TEMPLATES", "s:VOICE_HELP", "c:SPEECH:lights on:0", "c:SPEECH:good night:0"), items.map { it.key })
        assertEquals(HubItem.Setting(HubSetting.VOICE_HELP), items[4])
        val filtered = TriggerHubSections.build(TriggerKind.SPEECH, rows, { it in rows.keys }, 1, { _, _ -> null }, 0, allKinds)
        assertEquals(listOf("h:SPEECH", "s:VOICE_TEMPLATES", "s:VOICE_HELP", "c:SPEECH:lights on:0", "c:SPEECH:good night:0"), filtered.map { it.key })
    }

    @Test fun noVoiceRowsMeansNoSettingRowAndTheCardsDecideTheEmptyState() {
        val none = TriggerHubSections.build(TriggerKind.SPEECH, mapOf(TriggerKind.QR to listOf(row("q"))), { false }, 1, { _, _ -> null }, 0, allKinds)
        assertTrue(none.isEmpty())
        val items = TriggerHubSections.build(null, mapOf(TriggerKind.QR to listOf(row("q"))), { it == TriggerKind.QR }, 1, { _, _ -> null }, 0, allKinds)
        assertTrue(items.none { it is HubItem.Setting })
    }

    @Test fun aKindThatIsOnWithNoRowsKeepsItsHeaderButHasNoCards() {
        val items = TriggerHubSections.build(null, emptyMap(), { it == TriggerKind.QR }, 1, { _, _ -> null }, 0, allKinds)
        assertEquals(listOf("h:QR"), items.map { it.key })
        assertEquals(HubItem.Header(TriggerKind.QR, 0, true), items[0])
        assertTrue(items.none { it is HubItem.Card })
    }

    @Test fun aKindThatIsOffWithNoRowsShowsNothing() {
        assertTrue(TriggerHubSections.build(null, emptyMap(), { false }, 1, { _, _ -> null }, 0, allKinds).isEmpty())
    }

    @Test fun voiceOnWithNoRowsShowsHeaderAndHelpRow() {
        val items = TriggerHubSections.build(null, emptyMap(), { it == TriggerKind.SPEECH }, 1, { _, _ -> null }, 0, allKinds)
        assertEquals(listOf("h:SPEECH", "s:VOICE_TEMPLATES", "s:VOICE_HELP"), items.map { it.key })
        assertEquals(HubItem.Setting(HubSetting.VOICE_HELP), items[2])
    }

    @Test fun theCheckedStateIsPassedToTheTemplatesRowOnly() {
        for (on in listOf(true, false)) {
            val items = TriggerHubSections.build(
                null, emptyMap(), { it == TriggerKind.SPEECH }, 1, { _, _ -> null }, 0, allKinds,
                settingChecked = { if (it == HubSetting.VOICE_TEMPLATES) on else null },
            )
            assertEquals(HubItem.Setting(HubSetting.VOICE_TEMPLATES, on), items[1])
            assertEquals(HubItem.Setting(HubSetting.VOICE_HELP, null), items[2])
            assertEquals("s:VOICE_TEMPLATES", items[1].key)
        }
    }

    @Test fun aFilteredKindThatIsOnWithNoRowsShowsItsHeader() {
        val items = TriggerHubSections.build(TriggerKind.BEACON, mapOf(TriggerKind.QR to listOf(row("q"))), { true }, 1, { _, _ -> null }, 0, allKinds)
        assertEquals(listOf("h:BEACON"), items.map { it.key })
        val off = TriggerHubSections.build(TriggerKind.BEACON, emptyMap(), { false }, 1, { _, _ -> null }, 0, allKinds)
        assertTrue(off.isEmpty())
    }

    @Test fun aHeaderOnlyListIsNotEmpty() {
        val items = TriggerHubSections.build(null, emptyMap(), { it == TriggerKind.WIFI }, 1, { _, _ -> null }, 0, allKinds)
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
