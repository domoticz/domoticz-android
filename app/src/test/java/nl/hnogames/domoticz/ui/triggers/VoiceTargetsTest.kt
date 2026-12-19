package nl.hnogames.domoticz.ui.triggers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTargetsTest {
    @Test fun locksAreRefusedByValueAndByName() {
        assertFalse(VoiceTargets.allowed(19, "Door Lock", "Light/Switch", "Switch"))
        assertFalse(VoiceTargets.allowed(20, "Door Lock Inverted", "Light/Switch", "Switch"))
        // either one alone is enough
        assertFalse(VoiceTargets.allowed(19, null, null, null))
        assertFalse(VoiceTargets.allowed(0, "Door Lock", null, null))
        assertFalse(VoiceTargets.allowed(0, "Door Lock Inverted", null, null))
    }

    @Test fun securityIsRefused() {
        assertFalse(VoiceTargets.allowed(0, "Security", "Security", "Domoticz Security Panel"))
        assertFalse(VoiceTargets.allowed(0, "On/Off", "Security", "Security Panel"))
    }

    @Test fun ordinaryDevicesAreAllowed() {
        assertTrue(VoiceTargets.allowed(0, "On/Off", "Light/Switch", "Switch"))
        assertTrue(VoiceTargets.allowed(7, "Dimmer", "Lighting 2", "AC"))
        assertTrue(VoiceTargets.allowed(18, "Selector", "Light/Switch", "Selector Switch"))
        assertTrue(VoiceTargets.allowed(11, "Door Contact", "Light/Switch", "Switch"))
        assertTrue(VoiceTargets.allowed(0, null, "Scene", null))
    }
}
