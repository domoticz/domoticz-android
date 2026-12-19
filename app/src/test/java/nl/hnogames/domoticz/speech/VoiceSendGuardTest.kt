package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFixtures
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSendGuardTest {
    @Test fun locksAndSecurityPanelsAreRefused() {
        assertTrue(VoiceSendGuard.refuses(DeviceFixtures.device(switchTypeVal = 19)))
        assertTrue(VoiceSendGuard.refuses(DeviceFixtures.device(switchTypeVal = 20)))
        assertTrue(VoiceSendGuard.refuses(DeviceFixtures.device(type = "Security", subType = "Security Panel")))
        assertTrue(VoiceSendGuard.refuses(DeviceFixtures.device(switchType = "Security")))
    }

    @Test fun normalSwitchesAreNotRefused() {
        assertFalse(VoiceSendGuard.refuses(DeviceFixtures.device()))
        assertFalse(VoiceSendGuard.refuses(DeviceFixtures.device(switchTypeVal = 7)))
        assertFalse(VoiceSendGuard.refuses(DeviceFixtures.device(switchTypeVal = 18)))
    }
}
