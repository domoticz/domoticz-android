package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.card.SwitchPolarity
import nl.hnogames.domoticzapi.DomoticzValues
import org.junit.Assert.assertEquals
import org.junit.Test

class SwitchCommandPlanTest {
    private object V {
        const val ON_OFF = DomoticzValues.Device.Type.Value.ON_OFF
        const val BLINDS = DomoticzValues.Device.Type.Value.BLINDS
        const val BLINDSTOP = DomoticzValues.Device.Type.Value.BLINDSTOP
        const val BLINDPERCENTAGE = DomoticzValues.Device.Type.Value.BLINDPERCENTAGE
        const val BLINDPERCENTAGESTOP = DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP
        const val DOORLOCKINVERTED = DomoticzValues.Device.Type.Value.DOORLOCKINVERTED
        const val PUSH_ON_BUTTON = DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON
        const val PUSH_OFF_BUTTON = DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON
    }
    private val sw = DomoticzValues.Json.Url.Set.SWITCHES
    private val sc = DomoticzValues.Json.Url.Set.SCENES
    private val on = DomoticzValues.Device.Switch.Action.ON
    private val off = DomoticzValues.Device.Switch.Action.OFF
    private val dim = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL

    private fun device(type: Int, statusOn: Boolean, action: Int, value: String? = null, levels: List<String>? = null) =
        SwitchCommandPlan.plan(type, statusOn, false, null, levels, action, value)

    private fun scene(type: String, statusOn: Boolean, action: Int, group: Boolean = false) =
        SwitchCommandPlan.plan(0, statusOn, true, type, null, action, null)

    @Test fun toggleOnOffSwitchOffToOn() = assertEquals(SwitchCommand(sw, on, 0), device(V.ON_OFF, false, -1))

    @Test fun toggleOnOffSwitchOnToOff() = assertEquals(SwitchCommand(sw, off, 0), device(V.ON_OFF, true, -1))

    @Test fun explicitOnAndOff() {
        assertEquals(SwitchCommand(sw, on, 0), device(V.ON_OFF, false, 1))
        assertEquals(SwitchCommand(sw, off, 0), device(V.ON_OFF, true, 0))
    }

    @Test fun blindsAreInvertedForEveryBlindType() {
        for (t in listOf(V.BLINDS, V.BLINDSTOP, V.BLINDPERCENTAGE, V.BLINDPERCENTAGESTOP)) {
            assertEquals(SwitchCommand(sw, off, 0), device(t, false, -1))
            assertEquals(SwitchCommand(sw, on, 0), device(t, true, -1))
            assertEquals(SwitchCommand(sw, off, 0), device(t, true, 1))
            assertEquals(SwitchCommand(sw, on, 0), device(t, false, 0))
        }
    }

    @Test fun invertedLockIsInvertedLikeTheCard() {
        assertEquals(SwitchCommand(sw, off, 0), device(V.DOORLOCKINVERTED, false, -1))
        assertEquals(SwitchCommand(sw, on, 0), device(V.DOORLOCKINVERTED, true, -1))
    }

    @Test fun followsTheCardPolarityForEveryType() {
        // BLINDSTOP is left out on purpose: voice inverts it, the card does not (see blindsWithStopIsInverted).
        val types = listOf(V.ON_OFF, V.BLINDS, V.BLINDPERCENTAGE, V.BLINDPERCENTAGESTOP, V.DOORLOCKINVERTED)
        for (t in types) for (turnOn in listOf(true, false)) {
            val card = SwitchPolarity.wireAction(t, turnOn)
            assertEquals("type $t on=$turnOn", SwitchCommand(sw, card, 0), device(t, !turnOn, if (turnOn) 1 else 0))
        }
    }

    @Test fun blindsWithStopIsInverted() {
        assertEquals(SwitchCommand(sw, off, 0), device(V.BLINDSTOP, false, 1))
        assertEquals(SwitchCommand(sw, on, 0), device(V.BLINDSTOP, true, 0))
    }

    @Test fun pushOnAlwaysSendsOn() {
        assertEquals(SwitchCommand(sw, on, 0), device(V.PUSH_ON_BUTTON, true, -1))
        assertEquals(SwitchCommand(sw, on, 0), device(V.PUSH_ON_BUTTON, false, 0))
    }

    @Test fun pushOffAlwaysSendsOff() {
        assertEquals(SwitchCommand(sw, off, 0), device(V.PUSH_OFF_BUTTON, false, -1))
        assertEquals(SwitchCommand(sw, off, 0), device(V.PUSH_OFF_BUTTON, false, 1))
    }

    @Test fun pushButtonKeepsTheLevelValue() {
        assertEquals(SwitchCommand(sw, on, 10), device(V.PUSH_ON_BUTTON, false, 1, "B", listOf("A", "B")))
    }

    @Test fun selectorLevelFromName() {
        val levels = listOf("Off", "Eco", "Comfort")
        assertEquals(SwitchCommand(sw, dim, 20), device(V.ON_OFF, false, 1, "Comfort", levels))
        assertEquals(SwitchCommand(sw, dim, 10), device(V.ON_OFF, false, -1, "Eco", levels))
    }

    @Test fun selectorOffSendsLevelZero() {
        assertEquals(SwitchCommand(sw, dim, 0), device(V.ON_OFF, true, 0, "Eco", listOf("Off", "Eco")))
    }

    @Test fun selectorUnknownNameGivesTenPerLevel() {
        assertEquals(30, SwitchCommandPlan.selectorValue(listOf("a", "b", "c"), "zzz"))
    }

    @Test fun selectorWithoutLevelsOrValueIsZero() {
        assertEquals(0, SwitchCommandPlan.selectorValue(null, "a"))
        assertEquals(0, SwitchCommandPlan.selectorValue(listOf("a"), ""))
        assertEquals(0, SwitchCommandPlan.selectorValue(listOf("a"), null))
    }

    @Test fun blindWithValueUsesLevelWhenGoingOn() {
        val levels = listOf("Open", "Closed")
        assertEquals(SwitchCommand(sw, dim, 10), device(V.BLINDS, true, -1, "Closed", levels))
        assertEquals(SwitchCommand(sw, dim, 0), device(V.BLINDS, false, -1, "Closed", levels))
    }

    @Test fun sceneAlwaysSendsOn() {
        val t = DomoticzValues.Scene.Type.SCENE
        assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.ON, 0), scene(t, true, -1))
        assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.ON, 0), scene(t, false, 0))
    }

    @Test fun groupOnAndOff() {
        val t = DomoticzValues.Scene.Type.GROUP
        assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.ON, 0), scene(t, false, -1))
        assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.OFF, 0), scene(t, true, -1))
        assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.ON, 0), scene(t, true, 1))
        assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.OFF, 0), scene(t, false, 0))
    }
}
