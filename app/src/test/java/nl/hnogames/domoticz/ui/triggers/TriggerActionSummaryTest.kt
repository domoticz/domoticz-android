package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.ui.triggers.TriggerActionSummary.Op
import nl.hnogames.domoticz.ui.triggers.TriggerActionSummary.Step
import nl.hnogames.domoticzapi.DomoticzValues.Device.Type.Value as T
import org.junit.Assert.assertEquals
import org.junit.Test

class TriggerActionSummaryTest {
    private fun of(k: TriggerKind, type: Int? = null, sceneOrGroup: Boolean = false, scene: Boolean = false, value: String? = null) =
        TriggerActionSummary.of(k, type, sceneOrGroup, scene, value)

    private val scan = listOf(TriggerKind.NFC, TriggerKind.QR, TriggerKind.SPEECH)
    private val dir = listOf(TriggerKind.GEOFENCE, TriggerKind.WIFI, TriggerKind.BLUETOOTH, TriggerKind.BEACON)

    @Test fun scanToggleAndSetLevel() {
        for (k in scan) {
            assertEquals(TriggerActionSummary.Toggle(false), of(k, 0))
            assertEquals(TriggerActionSummary.SetLevel("Movie"), of(k, 0, value = "Movie"))
            assertEquals(TriggerActionSummary.Toggle(false), of(k, 0, value = ""))
        }
    }

    @Test fun directionalOnOff() {
        for (k in dir) assertEquals(TriggerActionSummary.Directional(Step(Op.ON), Step(Op.OFF)), of(k, 0))
    }

    @Test fun directionalWithLevel() {
        for (k in dir)
            assertEquals(TriggerActionSummary.Directional(Step(Op.SET_LEVEL, "Movie"), Step(Op.CLEAR_LEVEL)), of(k, 0, value = "Movie"))
    }

    @Test fun scenesActivate() {
        for (k in scan) assertEquals(TriggerActionSummary.Activate, of(k, null, sceneOrGroup = true, scene = true))
        for (k in dir)
            assertEquals(TriggerActionSummary.Directional(Step(Op.ON), Step(Op.NOTHING)), of(k, null, sceneOrGroup = true, scene = true))
    }

    @Test fun groupsFollowTheKind() {
        for (k in scan) assertEquals(TriggerActionSummary.Toggle(false), of(k, null, sceneOrGroup = true))
        for (k in dir) assertEquals(TriggerActionSummary.Directional(Step(Op.ON), Step(Op.GROUP_OFF)), of(k, null, sceneOrGroup = true))
    }

    @Test fun invertedDirectionalSwapsActions() {
        for (k in dir) for (t in listOf(T.BLINDS, T.BLINDPERCENTAGE, T.DOORLOCKINVERTED))
            assertEquals(TriggerActionSummary.Directional(Step(Op.OFF), Step(Op.ON)), of(k, t, value = "x"))
        // blind stop is inverted for QR and speech only
        for (k in dir) assertEquals(TriggerActionSummary.Directional(Step(Op.ON), Step(Op.OFF)), of(k, T.BLINDSTOP))
    }

    @Test fun invertedScanKinds() {
        assertEquals(TriggerActionSummary.Toggle(true), of(TriggerKind.NFC, T.BLINDS))
        assertEquals(TriggerActionSummary.Toggle(true), of(TriggerKind.NFC, T.DOORLOCKINVERTED))
        assertEquals(TriggerActionSummary.Toggle(false), of(TriggerKind.NFC, T.BLINDSTOP))
        assertEquals(TriggerActionSummary.Toggle(true), of(TriggerKind.QR, T.BLINDSTOP))
        assertEquals(TriggerActionSummary.Toggle(true), of(TriggerKind.SPEECH, T.BLINDPERCENTAGESTOP))
        assertEquals(TriggerActionSummary.Toggle(false), of(TriggerKind.QR, T.DOORLOCKINVERTED))
    }

    @Test fun pushButtonsSendTheirOwnAction() {
        for (k in TriggerKind.values()) {
            assertEquals(TriggerActionSummary.Push(true), of(k, T.PUSH_ON_BUTTON))
            assertEquals(TriggerActionSummary.Push(false), of(k, T.PUSH_OFF_BUTTON, value = "x"))
        }
    }
}
