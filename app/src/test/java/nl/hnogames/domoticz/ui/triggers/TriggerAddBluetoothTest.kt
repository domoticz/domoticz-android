package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerAddBluetoothTest {
    private val car = "AA:BB:CC:DD:EE:FF"
    private val s = AddTriggerState(
        kind = TriggerKind.BLUETOOTH, captured = car, capturedLabel = "Car kit", name = " Drive ",
    )

    private fun raw(name: String?, address: String?) = TriggerAddBluetooth.Raw(name, address)

    @Test fun readinessIsCheckedInOrder() {
        assertEquals(TriggerAddBluetooth.Readiness.NO_HARDWARE, TriggerAddBluetooth.readiness(false, true, true))
        assertEquals(TriggerAddBluetooth.Readiness.PERMISSION_NEEDED, TriggerAddBluetooth.readiness(true, false, true))
        assertEquals(TriggerAddBluetooth.Readiness.PERMISSION_NEEDED, TriggerAddBluetooth.readiness(true, false, false))
        assertEquals(TriggerAddBluetooth.Readiness.OFF, TriggerAddBluetooth.readiness(true, true, false))
        assertEquals(TriggerAddBluetooth.Readiness.READY, TriggerAddBluetooth.readiness(true, true, true))
    }

    @Test fun displayTextShowsDirectionMarksAndControlCharactersInsteadOfDroppingThem() {
        assertEquals("⟨U+202E⟩Car⟨U+202C⟩⟨U+200E⟩ kit⟨U+061C⟩", TriggerAddBluetooth.displayText("\u202ECar\u202C\u200E kit\u061C"))
        assertEquals("Car⟨U+0000⟩⟨U+0007⟩ kit", TriggerAddBluetooth.displayText("Car\u0000\u0007 kit"))
        assertEquals("Car⟨U+200B⟩ kit", TriggerAddBluetooth.displayText("Car\u200B kit"))
        assertEquals("Car ⟨U+000A⟩⟨U+0009⟩ kit", TriggerAddBluetooth.displayText("Car \n\t kit"))
        assertEquals("Café 🚗", TriggerAddBluetooth.displayText("Café 🚗"))
        assertNotEquals(TriggerAddBluetooth.displayText("Car kit"), TriggerAddBluetooth.displayText("Car kit\u200E"))
    }

    @Test fun displayTextGivesNullOnlyWhenThereIsNothingToShow() {
        assertNull(TriggerAddBluetooth.displayText(null))
        assertNull(TriggerAddBluetooth.displayText(""))
        assertNull(TriggerAddBluetooth.displayText("   "))
        assertEquals("⟨U+202E⟩", TriggerAddBluetooth.displayText("\u202E"))
    }

    @Test fun displayTextCutsLongNames() {
        val text = TriggerAddBluetooth.displayText("x".repeat(500))!!
        assertEquals(64, text.length)
        assertTrue(text.endsWith("…"))
    }

    @Test fun devicesAreCleanedDeduplicatedAndSorted() {
        val list = TriggerAddBluetooth.devices(
            listOf(
                raw("zeta", "11:11:11:11:11:11"), raw(null, "99:99:99:99:99:99"), raw("Alpha", "22:22:22:22:22:22"),
                raw("alpha dup", "22:22:22:22:22:22"), raw("bad", "not an address"), raw("none", null), raw(null, "00:00:00:00:00:01"),
                raw("beta", "aa:aa:aa:aa:aa:aa"),
            ),
        )
        assertEquals(
            listOf("22:22:22:22:22:22", "AA:AA:AA:AA:AA:AA", "11:11:11:11:11:11", "00:00:00:00:00:01", "99:99:99:99:99:99"),
            list.map { it.address },
        )
        assertEquals(listOf("Alpha", "beta", "zeta", null, null), list.map { it.name })
    }

    @Test fun labelShowsNameAndAddress() {
        assertEquals("Car kit · $car", TriggerAddBluetooth.label(TriggerAddBluetooth.Device(car, "Car kit")))
        assertEquals(car, TriggerAddBluetooth.label(TriggerAddBluetooth.Device(car, null)))
    }

    @Test fun suggestionUsesDeviceNameThenAddress() {
        assertEquals("Car kit", TriggerAddBluetooth.suggestion(s))
        assertEquals(car, TriggerAddBluetooth.suggestion(s.copy(capturedLabel = null)))
    }

    @Test fun entryStoresAddressAndName() {
        val e = TriggerAddBluetooth.entry(s)
        assertEquals(car, e.id)
        assertEquals("Drive", e.name)
    }

    @Test fun shownNameIsMadeSafeForBluetoothAndWifiOnly() {
        assertEquals("⟨U+202E⟩Car", TriggerKindUi.shownName(TriggerKind.BLUETOOTH, "\u202ECar"))
        assertEquals("⟨U+202E⟩Car", TriggerKindUi.shownName(TriggerKind.WIFI, "\u202ECar"))
        assertEquals("\u202ECar", TriggerKindUi.shownName(TriggerKind.NFC, "\u202ECar"))
    }

    @Test fun addFlowStaysOnTheCaptureStepUntilADeviceIsChosen() {
        val f = AddTriggerFlow
        val atCapture = f.next(f.chooseKind(f.start(), TriggerKind.BLUETOOTH))
        assertEquals(AddStep.CAPTURE, atCapture.step)
        assertEquals(AddStep.CAPTURE, f.next(atCapture).step)
        assertEquals(AddStep.NAME_REVIEW, f.next(f.capture(atCapture, car, "Car kit")).step)
    }
}
