package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePolicyTest {
    private val levelFamilies = setOf(DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT, DeviceFamily.BLINDS_PERCENT)

    @Test fun levelIsForDimmersLightsAndPercentBlinds() {
        for (f in DeviceFamily.values()) assertEquals(f.name, f in levelFamilies, VoicePolicy.controllable(VoiceIntent.LEVEL, f))
    }

    @Test fun setpointIsForThermostatsOnly() {
        for (f in DeviceFamily.values()) assertEquals(f.name, f == DeviceFamily.THERMOSTAT, VoicePolicy.controllable(VoiceIntent.SETPOINT, f))
    }

    @Test fun setIsTheUnion() {
        for (f in DeviceFamily.values())
            assertEquals(f.name, f in levelFamilies || f == DeviceFamily.THERMOSTAT, VoicePolicy.controllable(VoiceIntent.SET, f))
    }

    @Test fun noValueForTheRest() {
        for (f in listOf(
            DeviceFamily.SELECTOR, DeviceFamily.BLINDS, DeviceFamily.TOGGLE, DeviceFamily.PUSH, DeviceFamily.GROUP,
            DeviceFamily.SCENE, DeviceFamily.THERMOSTAT_MODE,
        )) for (i in listOf(VoiceIntent.LEVEL, VoiceIntent.SETPOINT, VoiceIntent.SET)) assertFalse("$i $f", VoicePolicy.takesValue(i, f))
    }

    @Test fun onAndOffAreAsBefore() {
        assertTrue(VoicePolicy.controllable(VoiceIntent.ON, DeviceFamily.SCENE))
        assertFalse(VoicePolicy.controllable(VoiceIntent.OFF, DeviceFamily.SCENE))
        assertFalse(VoicePolicy.controllable(VoiceIntent.ON, DeviceFamily.THERMOSTAT))
        assertFalse(VoicePolicy.controllable(VoiceIntent.OFF, DeviceFamily.THERMOSTAT))
        assertTrue(VoicePolicy.controllable(VoiceIntent.ON, DeviceFamily.DIMMER))
        assertFalse(VoicePolicy.takesValue(VoiceIntent.ON, DeviceFamily.DIMMER))
    }

    @Test fun setIsSettledByTheFamily() {
        assertEquals(VoiceIntent.LEVEL, VoicePolicy.valueIntent(VoiceIntent.SET, DeviceFamily.DIMMER))
        assertEquals(VoiceIntent.LEVEL, VoicePolicy.valueIntent(VoiceIntent.SET, DeviceFamily.BLINDS_PERCENT))
        assertEquals(VoiceIntent.SETPOINT, VoicePolicy.valueIntent(VoiceIntent.SET, DeviceFamily.THERMOSTAT))
        assertEquals(VoiceIntent.LEVEL, VoicePolicy.valueIntent(VoiceIntent.LEVEL, DeviceFamily.COLOR_LIGHT))
        assertNull(VoicePolicy.valueIntent(VoiceIntent.LEVEL, DeviceFamily.THERMOSTAT))
        assertNull(VoicePolicy.valueIntent(VoiceIntent.SET, DeviceFamily.TOGGLE))
        assertNull(VoicePolicy.valueIntent(VoiceIntent.ON, DeviceFamily.DIMMER))
    }

    @Test fun evohomeZone() {
        assertTrue(VoicePolicy.evohomeZone("Heating", "evohome"))
        assertFalse(VoicePolicy.evohomeZone("Heating", "Dummy"))
        assertFalse(VoicePolicy.evohomeZone("Thermostat", "evohome"))
        assertFalse(VoicePolicy.evohomeZone(null, null))
    }
}
