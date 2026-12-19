package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TriggerDisplayTextTest {
    private fun d(s: String?) = TriggerDisplayText.of(s)

    @Test fun plainNamesAreUnchanged() {
        for (n in listOf("Home", "My Net", "a  b", "Wi-Fi_5G (guest)", "x")) assertEquals(n, d(n))
        assertEquals("", d(null))
        assertEquals("", d(""))
        assertEquals("", d("   "))
    }

    @Test fun multibyteAndEmojiAreKeptAsTheyAre() {
        for (n in listOf("Café", "日本語ネット", "Привет", "شبكة", "Home 🏠", "👨\u200D👩\u200D👧 family", "🇳🇱", "1️⃣", "e\u0301")) assertEquals(n, d(n))
    }

    @Test fun invisibleMarksMakeANameDifferFromThePlainOne() {
        val home = d("Home")
        for (c in listOf('\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D', '\u202E', '\u2066', '\u2067', '\u2068', '\u2069', '\u061C', '\u200B', '\u200C', '\uFEFF')) {
            assertNotEquals("U+%04X".format(c.code), home, d("Home$c"))
            assertEquals("Home" + TriggerDisplayText.marker(c.code), d("Home$c"))
        }
        assertEquals("Home⟨U+200E⟩", d("Home\u200E"))
        assertEquals("⟨U+202E⟩emoH", d("\u202EemoH"))
        assertEquals("Home⟨U+061C⟩", d("Home\u061C"))
    }

    @Test fun invisibleNonFormatCharactersAreMarked() {
        val home = d("Home")
        for (cp in listOf(0xFE0F, 0xFE00, 0xE0100, 0xE01EF, 0x034F, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x180B, 0x180F, 0x2800, 0x3164, 0xFFA0, 0xE0002)) {
            val shown = d("Home" + String(Character.toChars(cp)))
            assertNotEquals("U+%04X".format(cp), home, shown)
            assertEquals("Home" + TriggerDisplayText.marker(cp), shown)
        }
        assertEquals("⟨U+3164⟩", d("\u3164"))
        assertEquals("⟨U+2800⟩", d("\u2800"))
        assertEquals("⟨U+E0100⟩", d(String(Character.toChars(0xE0100))))
    }

    @Test fun emojiSelectorAfterASymbolIsKept() {
        assertEquals("❤\uFE0F", d("❤\uFE0F"))
        assertEquals("Home ❤\uFE0F", d("Home ❤\uFE0F"))
        assertEquals("❤⟨U+FE00⟩", d("❤\uFE00"))
        assertEquals("a⟨U+FE0F⟩", d("a\uFE0F"))
        assertEquals("⟨U+FE0F⟩", d("\uFE0F"))
    }

    @Test fun controlAndPrivateUseCharactersAreMarked() {
        assertEquals("Home⟨U+0000⟩", d("Home\u0000"))
        assertEquals("Ho⟨U+0007⟩me", d("Ho\u0007me"))
        assertEquals("a⟨U+000A⟩b⟨U+0009⟩c", d("a\nb\tc"))
        assertEquals("a⟨U+E000⟩", d("a\uE000"))
        assertEquals("a⟨U+F0000⟩", d("a" + String(Character.toChars(0xF0000))))
        assertEquals("a⟨U+D800⟩", d("a\uD800"))
    }

    @Test fun otherWhitespaceIsMadeVisibleAndPlainSpacesAtTheEndsToo() {
        assertEquals("Home⟨U+00A0⟩", d("Home\u00A0"))
        assertEquals("a⟨U+3000⟩b", d("a\u3000b"))
        assertEquals("a⟨U+2028⟩b", d("a\u2028b"))
        assertNotEquals(d("Home"), d("Home "))
        assertEquals("Home␣", d("Home "))
        assertEquals("␣␣Home␣", d("  Home "))
        assertEquals("a b", d("a b"))
    }

    @Test fun aJoinerAloneIsMarkedButBetweenEmojiItIsKept() {
        assertEquals("a⟨U+200D⟩b", d("a\u200Db"))
        assertEquals("👨\u200D👩", d("👨\u200D👩"))
        assertEquals("👨⟨U+200D⟩", d("👨\u200D"))
    }

    @Test fun longTextIsCutToTheLimitWithAnEllipsis() {
        assertEquals("x".repeat(64), d("x".repeat(64)))
        val cut = d("x".repeat(65))
        assertEquals(64, cut.length)
        assertEquals("x".repeat(63) + "…", cut)
        assertEquals("y".repeat(23) + "…", TriggerDisplayText.of("y".repeat(100), 24))
    }

    @Test fun theCutNeverSplitsAMarkerOrASurrogatePair() {
        assertEquals("⟨U+200E⟩".repeat(7) + "…", d("\u200E".repeat(40)))
        assertEquals("🚗".repeat(31) + "…", d("🚗".repeat(80)))
    }

    @Test fun nameSuggestionUsesTheSafeTextForWifiAndBluetooth() {
        fun w(ssid: String) = TriggerNameSuggestion.suggest(TriggerKind.WIFI, ssid, null, null)
        assertEquals("Home", w("Home"))
        assertNotEquals(w("Home"), w("Home\u200E"))
        assertEquals("Home⟨U+202E⟩", w("Home\u202E"))
        assertEquals("Home⟨U+200E⟩ · Lamp", TriggerNameSuggestion.suggest(TriggerKind.WIFI, "Home\u200E", null, "Lamp"))
        assertNotEquals(
            TriggerNameSuggestion.suggest(TriggerKind.BLUETOOTH, "Car", "AA:BB:CC:DD:EE:FF", null),
            TriggerNameSuggestion.suggest(TriggerKind.BLUETOOTH, "Car\u200E", "AA:BB:CC:DD:EE:FF", null),
        )
        assertEquals(24, w("z".repeat(60)).length)
    }

    @Test fun theShownNameAndDetailOfWifiAndBluetoothAreSafeAndTheOthersUntouched() {
        assertEquals("Home⟨U+200E⟩", TriggerKindUi.shownName(TriggerKind.WIFI, "Home\u200E"))
        assertEquals("Car⟨U+202E⟩", TriggerKindUi.shownName(TriggerKind.BLUETOOTH, "Car\u202E"))
        assertEquals("Mine\u200E", TriggerKindUi.shownName(TriggerKind.NFC, "Mine\u200E"))
        assertEquals("Home", TriggerKindUi.shownName(TriggerKind.WIFI, "Home"))
        assertFalse(TriggerKindUi.shownName(TriggerKind.WIFI, "Home\u200E") == "Home")
    }

    @Test fun scannedHexOfTextWithHiddenCharactersShowsMarkers() {
        val hex = "a\u200Bb\nc".toByteArray().joinToString("") { "%02X".format(it) }
        assertEquals("a⟨U+200B⟩b⟨U+000A⟩c", TriggerDisplayText.of(TriggerQr.text(hex), 40))
    }
}
