package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.WifiTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterAddWifiTest {
    private val s = AddStarterState(kind = StarterKind.WIFI, captured = "Home", name = " Hall ")

    @Test fun normalizeStripsQuotesAndRejectsPlaceholders() {
        assertEquals("Home", StarterAddWifi.normalize("\"Home\""))
        assertEquals("Home", StarterAddWifi.normalize("Home"))
        assertEquals("My Net", StarterAddWifi.normalize("My Net"))
        assertNull(StarterAddWifi.normalize("<unknown ssid>"))
        assertNull(StarterAddWifi.normalize("\"<unknown ssid>\""))
        assertNull(StarterAddWifi.normalize(""))
        assertNull(StarterAddWifi.normalize("  "))
        assertNull(StarterAddWifi.normalize("\"\""))
        assertNull(StarterAddWifi.normalize(null))
    }

    @Test fun normalizeAgreesWithWhatTheWorkerSees() {
        for (raw in listOf("\"Home\"", "Home", "\"My Net\"", "a b")) {
            assertEquals(WifiTransition.currentSsid(raw, true), StarterAddWifi.normalize(raw))
        }
    }

    @Test fun storedEntryKeepsMatchingTheConnectedNetwork() {
        // an entry stored from a scan result, from a typed name and from the quoted current network all match what the worker sees
        for (chosen in listOf("Home", "\"Home\"")) {
            val stored = StarterAddWifi.normalize(chosen)
            val current = WifiTransition.currentSsid("\"Home\"", true)
            assertEquals(current, stored)
        }
    }

    @Test fun optionsListCleansSortsAndDropsTheConnectedNetwork() {
        val o = StarterAddWifi.options(
            true, true, "\"Home\"",
            listOf("zeta", "Home", null, "", "<unknown ssid>", "\"alpha\"", "Beta", "alpha", "Home"),
        )
        assertEquals("Home", o.connected)
        assertEquals(listOf("alpha", "Beta", "zeta"), o.networks)
        assertFalse(o.wifiOff)
        assertFalse(o.needsLocation)
    }

    @Test fun unknownConnectedNetworkIsNoSuggestion() {
        assertNull(StarterAddWifi.options(true, true, "<unknown ssid>", emptyList()).connected)
        assertNull(StarterAddWifi.options(true, true, null, emptyList()).connected)
    }

    @Test fun nothingIsOfferedWithoutLocationOrWifi() {
        val noLocation = StarterAddWifi.options(true, false, "Home", listOf("A"))
        assertNull(noLocation.connected)
        assertTrue(noLocation.networks.isEmpty())
        assertTrue(noLocation.needsLocation)
        assertFalse(noLocation.wifiOff)
        val off = StarterAddWifi.options(false, true, "Home", listOf("A"))
        assertNull(off.connected)
        assertTrue(off.networks.isEmpty())
        assertTrue(off.wifiOff)
        assertFalse(off.needsLocation)
        val both = StarterAddWifi.options(false, false, null, emptyList())
        assertTrue(both.wifiOff && both.needsLocation)
    }

    @Test fun settingsPanelFromAndroid10() {
        assertEquals("android.settings.panel.action.WIFI", StarterAddWifi.settingsAction(29))
        assertEquals("android.settings.panel.action.WIFI", StarterAddWifi.settingsAction(34))
        assertEquals("android.settings.WIFI_SETTINGS", StarterAddWifi.settingsAction(28))
    }

    @Test fun addStepRulesForWifi() {
        val f = AddStarterFlow
        val atCapture = f.next(f.chooseKind(f.start(), StarterKind.WIFI))
        assertEquals(AddStep.CAPTURE, atCapture.step)
        assertFalse(f.canAdvance(atCapture))
        val chosen = f.capture(atCapture, StarterAddWifi.normalize("\"Home\""))
        assertTrue(f.canAdvance(chosen))
        assertEquals(AddStep.NAME_REVIEW, f.next(chosen).step)
        // an unusable typed name never becomes the captured network
        assertFalse(f.canAdvance(f.capture(atCapture, StarterAddWifi.normalize("<unknown ssid>"))))
    }

    @Test fun suggestionIsTheNetworkName() {
        assertEquals("Home", StarterAddWifi.suggestion(s))
    }

    @Test fun entryCarriesTheNetworkAndName() {
        val e = StarterAddWifi.entry(s)
        assertEquals("Home", e.ssid)
        assertEquals("Hall", e.name)
    }

    @Test fun typedNameWithControlCharactersIsRefused() {
        assertEquals(StarterAddWifi.TypedError.CONTROL_CHARACTER, StarterAddWifi.validateTyped("Home\u0000"))
        assertEquals(StarterAddWifi.TypedError.CONTROL_CHARACTER, StarterAddWifi.validateTyped("a\nb"))
        assertEquals(StarterAddWifi.TypedError.CONTROL_CHARACTER, StarterAddWifi.validateTyped("a\tb"))
        assertEquals(StarterAddWifi.TypedError.CONTROL_CHARACTER, StarterAddWifi.validateTyped("a\u007Fb"))
    }

    @Test fun typedNameLongerThan32Utf8BytesIsRefused() {
        assertNull(StarterAddWifi.validateTyped("x".repeat(32)))
        assertEquals(StarterAddWifi.TypedError.TOO_LONG, StarterAddWifi.validateTyped("x".repeat(33)))
        // 16 two-byte letters fit, 17 do not; a 4-byte emoji counts 4
        assertNull(StarterAddWifi.validateTyped("é".repeat(16)))
        assertEquals(StarterAddWifi.TypedError.TOO_LONG, StarterAddWifi.validateTyped("é".repeat(17)))
        assertNull(StarterAddWifi.validateTyped("🚗".repeat(8)))
        assertEquals(StarterAddWifi.TypedError.TOO_LONG, StarterAddWifi.validateTyped("🚗".repeat(9)))
        // quotes are not stored, so they are not counted
        assertNull(StarterAddWifi.validateTyped("\"" + "x".repeat(32) + "\""))
    }

    @Test fun typedNameThatIsPlainAndUsableIsAccepted() {
        assertNull(StarterAddWifi.validateTyped("Home"))
        assertNull(StarterAddWifi.validateTyped("My Net 5G"))
        assertNull(StarterAddWifi.validateTyped("日本語"))
        assertEquals(StarterAddWifi.TypedError.UNUSABLE, StarterAddWifi.validateTyped(null))
        assertEquals(StarterAddWifi.TypedError.UNUSABLE, StarterAddWifi.validateTyped("   "))
        assertEquals(StarterAddWifi.TypedError.UNUSABLE, StarterAddWifi.validateTyped("<unknown ssid>"))
    }

    @Test fun scannedNamesStayRawInTheOptions() {
        val o = StarterAddWifi.options(true, true, null, listOf("Home\u200E", "Home"))
        assertEquals(listOf("Home", "Home\u200E"), o.networks)
    }

    @Test fun locationServicesHintOnlyWhenWifiAndPermissionAreFineButLocationIsOff() {
        val ok = StarterAddWifi.options(true, true, null, emptyList())
        assertTrue(StarterAddWifi.showLocationServicesHint(ok, false))
        assertFalse(StarterAddWifi.showLocationServicesHint(ok, true))
        assertFalse(StarterAddWifi.showLocationServicesHint(StarterAddWifi.options(false, true, null, emptyList()), false))
        assertFalse(StarterAddWifi.showLocationServicesHint(StarterAddWifi.options(true, false, null, emptyList()), false))
    }
}
