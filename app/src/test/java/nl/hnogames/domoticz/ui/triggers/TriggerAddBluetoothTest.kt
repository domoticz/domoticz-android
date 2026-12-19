package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerAddBluetoothTest {
    private val car = "AA:BB:CC:DD:EE:FF"
    private val s = AddTriggerState(
        kind = TriggerKind.BLUETOOTH, captured = car, capturedLabel = "Car kit", deviceIdx = 7, deviceName = "Lamp", value = "Level 2", name = " Drive ",
    )

    private fun raw(name: String?, address: String?) = TriggerAddBluetooth.Raw(name, address)

    private fun row(id: String, name: String = "") = TriggerRow(TriggerDraft(TriggerKey(id, 0), name = name), TriggerServerState.Active)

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

    @Test fun existingFindsTheRowByAddress() {
        val rows = listOf(row("11:11:11:11:11:11", "Other"), row(car, "Drive"))
        assertEquals(car, TriggerAddBluetooth.existing(rows, TriggerAddBluetooth.Device(car, "Car kit"))?.draft?.key?.id)
        assertEquals(car, TriggerAddBluetooth.existing(rows, TriggerAddBluetooth.Device(car.lowercase(), null))?.draft?.key?.id)
        assertNull(TriggerAddBluetooth.existing(rows, TriggerAddBluetooth.Device("22:22:22:22:22:22", "Other")))
    }

    @Test fun existingDoesNotMatchANameWhenAnAddressIsStored() {
        // the trigger is called like another device, but is bound to the car
        val rows = listOf(row(car, "Speaker"))
        assertNull(TriggerAddBluetooth.existing(rows, TriggerAddBluetooth.Device("22:22:22:22:22:22", "Speaker")))
    }

    @Test fun existingFindsAnOldEntryByName() {
        val rows = listOf(row("Car kit", "Car kit"))
        assertEquals("Car kit", TriggerAddBluetooth.existing(rows, TriggerAddBluetooth.Device(car, "Car kit"))?.draft?.key?.id)
        assertNull(TriggerAddBluetooth.existing(rows, TriggerAddBluetooth.Device(car, "Speaker")))
    }

    @Test fun suggestionUsesDeviceNameThenAddress() {
        assertEquals("Car kit · Lamp", TriggerAddBluetooth.suggestion(s))
        assertEquals(car + " · Lamp", TriggerAddBluetooth.suggestion(s.copy(capturedLabel = null)))
        assertEquals("Car kit", TriggerAddBluetooth.suggestion(s.copy(deviceIdx = 0, deviceName = "")))
    }

    @Test fun entryStoresAddressAndName() {
        val e = TriggerAddBluetooth.entry(s, "srv", "Home server", "pw", turnOn = true)
        assertEquals(car, e.id)
        assertEquals("Drive", e.name)
        assertEquals(7, e.switchIdx)
        assertEquals("Lamp", e.switchName)
        assertEquals("Level 2", e.value)
        assertEquals("pw", e.switchPassword)
        assertEquals("srv", e.serverId)
        assertTrue(e.isEnabled)
    }

    @Test fun entryWithoutDeviceIsNeverEnabledAndHasNoLeftovers() {
        val e = TriggerAddBluetooth.entry(s.copy(deviceIdx = 0, deviceSkipped = true), null, null, "pw", turnOn = true)
        assertFalse(e.isEnabled)
        assertEquals(0, e.switchIdx)
        assertNull(e.switchName)
        assertNull(e.value)
        assertEquals("", e.switchPassword)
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
        assertEquals(AddStep.ACTION, f.next(f.capture(atCapture, car, "Car kit")).step)
    }
}
