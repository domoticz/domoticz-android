package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.WifiFacts
import nl.hnogames.domoticz.triggers.WifiTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerAddWifiTest {
    private val s = AddTriggerState(kind = TriggerKind.WIFI, captured = "Home", deviceIdx = 7, deviceName = "Lamp", value = "Level 2", name = " Hall ")

    @Test fun normalizeStripsQuotesAndRejectsPlaceholders() {
        assertEquals("Home", TriggerAddWifi.normalize("\"Home\""))
        assertEquals("Home", TriggerAddWifi.normalize("Home"))
        assertEquals("My Net", TriggerAddWifi.normalize("My Net"))
        assertNull(TriggerAddWifi.normalize("<unknown ssid>"))
        assertNull(TriggerAddWifi.normalize("\"<unknown ssid>\""))
        assertNull(TriggerAddWifi.normalize(""))
        assertNull(TriggerAddWifi.normalize("  "))
        assertNull(TriggerAddWifi.normalize("\"\""))
        assertNull(TriggerAddWifi.normalize(null))
    }

    @Test fun normalizeAgreesWithWhatTheWorkerSees() {
        for (raw in listOf("\"Home\"", "Home", "\"My Net\"", "a b")) {
            assertEquals(WifiTransition.currentSsid(raw, true), TriggerAddWifi.normalize(raw))
        }
    }

    @Test fun storedEntryKeepsMatchingTheConnectedNetwork() {
        // an entry stored from a scan result, from a typed name and from the quoted current network all match what the worker sees
        for (chosen in listOf("Home", "\"Home\"")) {
            val stored = TriggerAddWifi.normalize(chosen)
            val facts = listOf(WifiFacts("Other", true), WifiFacts(stored, true))
            val current = WifiTransition.currentSsid("\"Home\"", true)
            assertEquals(facts[1], WifiTransition.match(facts, current))
        }
        // an entry stored by the old screen (the plain SSID) is found by the duplicate check
        assertEquals("Home", TriggerAddWifi.existing(listOf(row("Home")), "\"Home\"")?.draft?.key?.id)
    }

    @Test fun optionsListCleansSortsAndDropsTheConnectedNetwork() {
        val o = TriggerAddWifi.options(
            true, true, "\"Home\"",
            listOf("zeta", "Home", null, "", "<unknown ssid>", "\"alpha\"", "Beta", "alpha", "Home"),
        )
        assertEquals("Home", o.connected)
        assertEquals(listOf("alpha", "Beta", "zeta"), o.networks)
        assertFalse(o.wifiOff)
        assertFalse(o.needsLocation)
    }

    @Test fun unknownConnectedNetworkIsNoSuggestion() {
        assertNull(TriggerAddWifi.options(true, true, "<unknown ssid>", emptyList()).connected)
        assertNull(TriggerAddWifi.options(true, true, null, emptyList()).connected)
    }

    @Test fun nothingIsOfferedWithoutLocationOrWifi() {
        val noLocation = TriggerAddWifi.options(true, false, "Home", listOf("A"))
        assertNull(noLocation.connected)
        assertTrue(noLocation.networks.isEmpty())
        assertTrue(noLocation.needsLocation)
        assertFalse(noLocation.wifiOff)
        val off = TriggerAddWifi.options(false, true, "Home", listOf("A"))
        assertNull(off.connected)
        assertTrue(off.networks.isEmpty())
        assertTrue(off.wifiOff)
        assertFalse(off.needsLocation)
        val both = TriggerAddWifi.options(false, false, null, emptyList())
        assertTrue(both.wifiOff && both.needsLocation)
    }

    @Test fun existingFindsAStoredNetworkOnly() {
        val rows = listOf(row("Home"), row("Office"))
        assertEquals("Office", TriggerAddWifi.existing(rows, "Office")?.draft?.key?.id)
        assertNull(TriggerAddWifi.existing(rows, "Other"))
        assertNull(TriggerAddWifi.existing(rows, null))
        assertNull(TriggerAddWifi.existing(rows, "<unknown ssid>"))
    }

    @Test fun settingsPanelFromAndroid10() {
        assertEquals("android.settings.panel.action.WIFI", TriggerAddWifi.settingsAction(29))
        assertEquals("android.settings.panel.action.WIFI", TriggerAddWifi.settingsAction(34))
        assertEquals("android.settings.WIFI_SETTINGS", TriggerAddWifi.settingsAction(28))
    }

    @Test fun addStepRulesForWifi() {
        val f = AddTriggerFlow
        val atCapture = f.next(f.chooseKind(f.start(), TriggerKind.WIFI))
        assertEquals(AddStep.CAPTURE, atCapture.step)
        assertFalse(f.canAdvance(atCapture))
        val chosen = f.capture(atCapture, TriggerAddWifi.normalize("\"Home\""))
        assertTrue(f.canAdvance(chosen))
        assertEquals(AddStep.ACTION, f.next(chosen).step)
        // an unusable typed name never becomes the captured network
        assertFalse(f.canAdvance(f.capture(atCapture, TriggerAddWifi.normalize("<unknown ssid>"))))
    }

    @Test fun suggestionJoinsNetworkAndDevice() {
        assertEquals("Home · Lamp", TriggerAddWifi.suggestion(s))
        assertEquals("Home", TriggerAddWifi.suggestion(s.copy(deviceIdx = 0, deviceName = "")))
    }

    @Test fun entryCarriesTheLinkedDevice() {
        val e = TriggerAddWifi.entry(s, "srv", "Home server", "pw", turnOn = true)
        assertEquals("Home", e.ssid)
        assertEquals("Hall", e.name)
        assertEquals(7, e.switchIdx)
        assertEquals("Lamp", e.switchName)
        assertEquals("Level 2", e.value)
        assertEquals("pw", e.switchPassword)
        assertEquals("srv", e.serverId)
        assertTrue(e.isEnabled)
    }

    @Test fun entryWithoutDeviceIsNeverEnabledAndHasNoLeftovers() {
        val e = TriggerAddWifi.entry(s.copy(deviceIdx = 0, deviceSkipped = true), null, null, "pw", turnOn = true)
        assertFalse(e.isEnabled)
        assertEquals(0, e.switchIdx)
        assertNull(e.switchName)
        assertNull(e.value)
        assertEquals("", e.switchPassword)
    }

    @Test fun typedNameWithControlCharactersIsRefused() {
        assertEquals(TriggerAddWifi.TypedError.CONTROL_CHARACTER, TriggerAddWifi.validateTyped("Home\u0000"))
        assertEquals(TriggerAddWifi.TypedError.CONTROL_CHARACTER, TriggerAddWifi.validateTyped("a\nb"))
        assertEquals(TriggerAddWifi.TypedError.CONTROL_CHARACTER, TriggerAddWifi.validateTyped("a\tb"))
        assertEquals(TriggerAddWifi.TypedError.CONTROL_CHARACTER, TriggerAddWifi.validateTyped("a\u007Fb"))
    }

    @Test fun typedNameLongerThan32Utf8BytesIsRefused() {
        assertNull(TriggerAddWifi.validateTyped("x".repeat(32)))
        assertEquals(TriggerAddWifi.TypedError.TOO_LONG, TriggerAddWifi.validateTyped("x".repeat(33)))
        // 16 two-byte letters fit, 17 do not; a 4-byte emoji counts 4
        assertNull(TriggerAddWifi.validateTyped("é".repeat(16)))
        assertEquals(TriggerAddWifi.TypedError.TOO_LONG, TriggerAddWifi.validateTyped("é".repeat(17)))
        assertNull(TriggerAddWifi.validateTyped("🚗".repeat(8)))
        assertEquals(TriggerAddWifi.TypedError.TOO_LONG, TriggerAddWifi.validateTyped("🚗".repeat(9)))
        // quotes are not stored, so they are not counted
        assertNull(TriggerAddWifi.validateTyped("\"" + "x".repeat(32) + "\""))
    }

    @Test fun typedNameThatIsPlainAndUsableIsAccepted() {
        assertNull(TriggerAddWifi.validateTyped("Home"))
        assertNull(TriggerAddWifi.validateTyped("My Net 5G"))
        assertNull(TriggerAddWifi.validateTyped("日本語"))
        assertEquals(TriggerAddWifi.TypedError.UNUSABLE, TriggerAddWifi.validateTyped(null))
        assertEquals(TriggerAddWifi.TypedError.UNUSABLE, TriggerAddWifi.validateTyped("   "))
        assertEquals(TriggerAddWifi.TypedError.UNUSABLE, TriggerAddWifi.validateTyped("<unknown ssid>"))
    }

    @Test fun scannedNamesStayRawInTheOptions() {
        val o = TriggerAddWifi.options(true, true, null, listOf("Home\u200E", "Home"))
        assertEquals(listOf("Home", "Home\u200E"), o.networks)
    }

    @Test fun locationServicesHintOnlyWhenWifiAndPermissionAreFineButLocationIsOff() {
        val ok = TriggerAddWifi.options(true, true, null, emptyList())
        assertTrue(TriggerAddWifi.showLocationServicesHint(ok, false))
        assertFalse(TriggerAddWifi.showLocationServicesHint(ok, true))
        assertFalse(TriggerAddWifi.showLocationServicesHint(TriggerAddWifi.options(false, true, null, emptyList()), false))
        assertFalse(TriggerAddWifi.showLocationServicesHint(TriggerAddWifi.options(true, false, null, emptyList()), false))
    }

    private fun row(id: String) = TriggerRow(TriggerDraft(TriggerKey(id, 0)), TriggerServerState.Active)
}
