package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterAddBluetoothTest {
    private val car = "AA:BB:CC:DD:EE:FF"
    private val s = AddStarterState(
        kind = StarterKind.BLUETOOTH, captured = car, capturedLabel = "Car kit", name = " Drive ",
    )

    private fun raw(name: String?, address: String?) = StarterAddBluetooth.Raw(name, address)

    @Test fun readinessIsCheckedInOrder() {
        assertEquals(StarterAddBluetooth.Readiness.NO_HARDWARE, StarterAddBluetooth.readiness(false, true, true))
        assertEquals(StarterAddBluetooth.Readiness.PERMISSION_NEEDED, StarterAddBluetooth.readiness(true, false, true))
        assertEquals(StarterAddBluetooth.Readiness.PERMISSION_NEEDED, StarterAddBluetooth.readiness(true, false, false))
        assertEquals(StarterAddBluetooth.Readiness.OFF, StarterAddBluetooth.readiness(true, true, false))
        assertEquals(StarterAddBluetooth.Readiness.READY, StarterAddBluetooth.readiness(true, true, true))
    }

    @Test fun displayTextShowsDirectionMarksAndControlCharactersInsteadOfDroppingThem() {
        assertEquals("⟨U+202E⟩Car⟨U+202C⟩⟨U+200E⟩ kit⟨U+061C⟩", StarterAddBluetooth.displayText("\u202ECar\u202C\u200E kit\u061C"))
        assertEquals("Car⟨U+0000⟩⟨U+0007⟩ kit", StarterAddBluetooth.displayText("Car\u0000\u0007 kit"))
        assertEquals("Car⟨U+200B⟩ kit", StarterAddBluetooth.displayText("Car\u200B kit"))
        assertEquals("Car ⟨U+000A⟩⟨U+0009⟩ kit", StarterAddBluetooth.displayText("Car \n\t kit"))
        assertEquals("Café 🚗", StarterAddBluetooth.displayText("Café 🚗"))
        assertNotEquals(StarterAddBluetooth.displayText("Car kit"), StarterAddBluetooth.displayText("Car kit\u200E"))
    }

    @Test fun displayTextGivesNullOnlyWhenThereIsNothingToShow() {
        assertNull(StarterAddBluetooth.displayText(null))
        assertNull(StarterAddBluetooth.displayText(""))
        assertNull(StarterAddBluetooth.displayText("   "))
        assertEquals("⟨U+202E⟩", StarterAddBluetooth.displayText("\u202E"))
    }

    @Test fun displayTextCutsLongNames() {
        val text = StarterAddBluetooth.displayText("x".repeat(500))!!
        assertEquals(64, text.length)
        assertTrue(text.endsWith("…"))
    }

    @Test fun devicesAreCleanedDeduplicatedAndSorted() {
        val list = StarterAddBluetooth.devices(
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
        assertEquals("Car kit · $car", StarterAddBluetooth.label(StarterAddBluetooth.Device(car, "Car kit")))
        assertEquals(car, StarterAddBluetooth.label(StarterAddBluetooth.Device(car, null)))
    }

    @Test fun suggestionUsesDeviceNameThenAddress() {
        assertEquals("Car kit", StarterAddBluetooth.suggestion(s))
        assertEquals(car, StarterAddBluetooth.suggestion(s.copy(capturedLabel = null)))
    }

    @Test fun entryStoresAddressAndName() {
        val e = StarterAddBluetooth.entry(s)
        assertEquals(car, e.id)
        assertEquals("Drive", e.name)
    }

    @Test fun shownNameIsMadeSafeForBluetoothAndWifiOnly() {
        assertEquals("⟨U+202E⟩Car", StarterKindUi.shownName(StarterKind.BLUETOOTH, "\u202ECar"))
        assertEquals("⟨U+202E⟩Car", StarterKindUi.shownName(StarterKind.WIFI, "\u202ECar"))
        assertEquals("\u202ECar", StarterKindUi.shownName(StarterKind.NFC, "\u202ECar"))
    }

    @Test fun addFlowStaysOnTheCaptureStepUntilADeviceIsChosen() {
        val f = AddStarterFlow
        val atCapture = f.next(f.chooseKind(f.start(), StarterKind.BLUETOOTH))
        assertEquals(AddStep.CAPTURE, atCapture.step)
        assertEquals(AddStep.CAPTURE, f.next(atCapture).step)
        assertEquals(AddStep.NAME_REVIEW, f.next(f.capture(atCapture, car, "Car kit")).step)
    }
}
