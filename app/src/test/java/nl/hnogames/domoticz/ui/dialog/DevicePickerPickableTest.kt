package nl.hnogames.domoticz.ui.dialog

import nl.hnogames.domoticz.ui.device.DeviceFixtures
import org.junit.Assert.assertEquals
import org.junit.Test

class DevicePickerPickableTest {
    private val lamp = DeviceFixtures.device(idx = 1, name = "Lamp")
    private val lock = DeviceFixtures.device(idx = 2, name = "Front door", switchTypeVal = 19)
    private val lockInverted = DeviceFixtures.device(idx = 3, name = "Back door", switchTypeVal = 20)
    private val protectedLamp = DeviceFixtures.device(idx = 4, name = "Safe lamp", extra = { put("Protected", true) })
    private val panel = DeviceFixtures.device(idx = 5, name = "Alarm", type = "Security", subType = "Security Panel", switchTypeVal = 0)
    private val hidden = DeviceFixtures.device(idx = 6, name = "$" + "hidden")
    private val all = listOf(lamp, lock, lockInverted, protectedLamp, panel, hidden)

    @Test fun nonVoicePickerKeepsLocksAndProtectedDevices() {
        val p = DevicePickerPickable.pickable(all)
        assertEquals(0, p.skipped)
        // today's rule: locks and protected devices are offered; hidden ones and an inverted lock (not switchable by a starter) are not
        assertEquals(listOf(1, 2, 4, 5), p.devices.map { it.idx })
    }

    @Test fun voicePickerLeavesOutLocksSecurityAndProtectedAndCountsThem() {
        val p = DevicePickerPickable.pickable(all, voice = true)
        assertEquals(listOf(1), p.devices.map { it.idx })
        assertEquals(3, p.skipped)
    }

    @Test fun theSensorPickerOffersTheDevicesWithANumber() {
        val thermometer = DeviceFixtures.sensor(data = "19.5 C", idx = 9) { put("Temp", 19.5) }
        val p = DevicePickerPickable.sensors(all + thermometer)
        assertEquals(listOf(9), p.devices.map { it.idx })
        assertEquals(0, p.skipped)
    }

    @Test fun skippedStaysZeroWhenNothingIsLeftOut() {
        assertEquals(0, DevicePickerPickable.pickable(listOf(lamp), voice = true).skipped)
    }
}
