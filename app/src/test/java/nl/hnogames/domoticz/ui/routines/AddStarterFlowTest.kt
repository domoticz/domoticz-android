package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddStarterFlowTest {
    private val f = AddStarterFlow

    private fun atCapture() = f.next(f.chooseKind(f.start(), StarterKind.WIFI))
    private fun atName() = f.next(f.capture(atCapture(), "MyNet"))

    @Test fun startsAtSourceCannotAdvanceWithoutKind() {
        val s = f.start()
        assertEquals(AddStep.SOURCE, s.step)
        assertFalse(f.canAdvance(s))
        assertEquals(s, f.next(s))
    }

    @Test fun happyPathReachesNameReview() {
        assertEquals(AddStep.CAPTURE, atCapture().step)
        val s = atName()
        assertEquals(AddStep.NAME_REVIEW, s.step)
        assertFalse(f.canSave(s))
        val named = f.rename(s, "Home")
        assertTrue(f.canSave(named))
        assertEquals(named, f.next(named))
    }

    @Test fun captureNeedsText() {
        assertFalse(f.canAdvance(atCapture()))
        assertFalse(f.canAdvance(f.capture(atCapture(), "  ")))
        assertEquals(AddStep.CAPTURE, f.next(atCapture()).step)
    }

    @Test fun aChangeLeavesTheFlowFromTheCaptureStep() {
        val changing = AddStarterState(step = AddStep.CAPTURE, kind = StarterKind.WIFI, captured = "home", changing = true)
        assertNull(AddStarterFlow.back(changing))
        assertEquals(AddStep.CAPTURE, AddStarterFlow.back(changing.copy(step = AddStep.NAME_REVIEW))!!.step)
        assertEquals(changing, AddStarterState.fromMap(changing.toMap()))
        // the radius goes back to the choice of the place first
        val place = changing.copy(kind = StarterKind.GEOFENCE, captured = null, latitude = 52.0, longitude = 5.0)
        val choose = AddStarterFlow.back(place)!!
        assertNull(choose.latitude)
        assertNull(AddStarterFlow.back(choose))
    }

    @Test fun backWalksBackAndExitsAtSource() {
        assertEquals(AddStep.CAPTURE, f.back(atName())!!.step)
        assertEquals(AddStep.SOURCE, f.back(atCapture())!!.step)
        assertNull(f.back(f.start()))
    }

    @Test fun changingKindDropsCapture() {
        val s = f.chooseKind(f.capture(atCapture(), "MyNet"), StarterKind.NFC)
        assertNull(s.captured)
        assertEquals("MyNet", f.chooseKind(f.capture(atCapture(), "MyNet"), StarterKind.WIFI).captured)
    }

    @Test fun suggestionNeverOverwritesTypedName() {
        val s = f.suggestName(atName(), "MyNet")
        assertEquals("MyNet", s.name)
        val typed = f.suggestName(f.rename(s, "Mine"), "Other")
        assertEquals("Mine", typed.name)
    }

    @Test fun roundTripsThroughPlainMap() {
        val s = f.rename(atName(), "Home")
        val m = s.toMap()
        for (v in m.values) assertTrue(v == null || v is String || v is Int || v is Double || v is Boolean)
        assertEquals(s, AddStarterState.fromMap(m))
    }

    @Test fun capturedLabelSurvivesTheMapAndIsDroppedWithTheKind() {
        val s = f.capture(f.chooseKind(f.start(), StarterKind.BLUETOOTH), "AA:BB:CC:DD:EE:FF", "Car")
        assertEquals("Car", s.capturedLabel)
        assertEquals(s, AddStarterState.fromMap(s.toMap()))
        val other = f.chooseKind(s, StarterKind.WIFI)
        assertNull(other.captured)
        assertNull(other.capturedLabel)
        assertNull(f.capture(s, "11:22:33:44:55:66").capturedLabel)
    }

    @Test fun badMapStartsOver() {
        assertEquals(f.start(), AddStarterState.fromMap(null))
        assertEquals(f.start(), AddStarterState.fromMap(mapOf("step" to "CAPTURE")))
        assertEquals(f.start(), AddStarterState.fromMap(mapOf("step" to "CAPTURE", "kind" to "NOPE")))
        val s = AddStarterState.fromMap(mapOf("step" to 7, "kind" to "NFC", "major" to "x"))
        assertEquals(AddStep.SOURCE, s.step)
        assertEquals(StarterKind.NFC, s.kind)
        assertEquals(0, s.major)
        // the device step is gone: state saved at it starts at the source again
        assertEquals(AddStep.SOURCE, AddStarterState.fromMap(mapOf("step" to "ACTION", "kind" to "NFC")).step)
    }

    @Test fun savedMapOfEveryKindHoldsOnlyPlainValuesAndTheRawCapturedText() {
        val ssid = "Home\u200E \u202E\u0000é🚗"
        val label = "Car\u061C kit"
        for (kind in StarterKind.values()) {
            val captured = when (kind) {
                StarterKind.WIFI -> ssid
                StarterKind.BLUETOOTH -> "AA:BB:CC:DD:EE:FF"
                else -> "abc123"
            }
            val labelOf = if (kind == StarterKind.BLUETOOTH) label else null
            val s = f.next(f.capture(f.next(f.chooseKind(f.start(), kind)), captured, labelOf))
            val map = s.toMap()
            for ((k, v) in map) {
                assertTrue("$kind $k holds a ${v?.javaClass}", v == null || v is String || v is Int || v is Double || v is Boolean)
            }
            assertEquals(captured, map["captured"])
            assertEquals(labelOf, map["capturedLabel"])
            // survives a save and restore as it was: nothing is made safe or cleaned in the stored state
            assertEquals(s, AddStarterState.fromMap(map))
        }
    }

    @Test fun beaconKeepsMajorAndMinorThroughSavedStateAndDropsThemWithTheKind() {
        val atBeacon = f.next(f.chooseKind(f.start(), StarterKind.BEACON))
        val s = f.next(f.captureBeacon(atBeacon, "c5eac9cc-4643-4e2c-a368-a7f3d5a34341", 65535, 7))
        assertEquals(AddStep.NAME_REVIEW, s.step)
        assertEquals(65535, s.toMap()["major"])
        assertEquals(7, s.toMap()["minor"])
        assertEquals(s, AddStarterState.fromMap(s.toMap()))
        // a plain capture or another kind never keeps an old beacon's numbers
        assertEquals(0, f.capture(s, "x").major)
        assertEquals(0, f.chooseKind(s, StarterKind.QR).minor)
        assertNull(f.chooseKind(s, StarterKind.QR).captured)
        // older saved state has no numbers
        assertEquals(0, AddStarterState.fromMap(s.toMap() - "major" - "minor").major)
    }

    private fun atVoice() = f.next(f.chooseKind(f.start(), StarterKind.SPEECH))

    @Test fun voiceCaptureNeedsAPhraseAndGoesOn() {
        val s = atVoice()
        assertEquals(AddStep.CAPTURE, s.step)
        assertEquals(StarterKind.SPEECH, s.kind)
        assertFalse(f.canAdvance(s))
        assertFalse(f.canAdvance(f.capture(s, "  ")))
        val withPhrase = f.capture(s, "lights on")
        assertTrue(f.canAdvance(withPhrase))
        assertEquals(AddStep.NAME_REVIEW, f.next(withPhrase).step)
    }

    @Test fun voiceStateSurvivesThePlainMap() {
        val s = f.next(f.capture(atVoice(), "lights on"))
        val m = s.toMap()
        assertEquals(s, AddStarterState.fromMap(m))
        assertEquals("SPEECH", m["kind"])
        for ((k, v) in m) assertTrue("$k holds a ${v?.javaClass}", v == null || v is String || v is Int || v is Double || v is Boolean)
    }

    private fun atPlace() = f.next(f.chooseKind(f.start(), StarterKind.GEOFENCE))
    private fun withPlace() = f.capturePlace(atPlace(), 52.37, 4.9, "Dam 1")

    @Test fun placeSurvivesThePlainMapWithDoublesAndRadius() {
        val s = f.setRadius(withPlace(), 750)
        val m = s.toMap()
        assertEquals(52.37, m["latitude"] as Double, 0.0)
        assertEquals(750, m["radius"])
        for (v in m.values) assertTrue(v == null || v is String || v is Int || v is Double || v is Boolean)
        assertEquals(s, AddStarterState.fromMap(m))
        // numbers that came back as another Number type (a Bundle or JSON round trip) are read the same
        assertEquals(s, AddStarterState.fromMap(m + mapOf("radius" to 750L, "latitude" to 52.37)))
    }

    @Test fun corruptPlaceValuesFallBack() {
        val base = mapOf("step" to "CAPTURE", "kind" to "GEOFENCE")
        assertNull(AddStarterState.fromMap(base + mapOf("latitude" to "x", "longitude" to 4.0)).latitude)
        assertNull(AddStarterState.fromMap(base + mapOf("latitude" to 91.0, "longitude" to 4.0)).longitude)
        assertNull(AddStarterState.fromMap(base + mapOf("latitude" to Double.NaN, "longitude" to 4.0)).latitude)
        assertNull(AddStarterState.fromMap(base + mapOf("latitude" to 10.0, "longitude" to 181.0)).latitude)
        assertNull(AddStarterState.fromMap(base + mapOf("latitude" to 10.0)).latitude)
        assertEquals(StarterRadius.DEFAULT, AddStarterState.fromMap(base + mapOf("radius" to 5)).radius)
        assertEquals(StarterRadius.DEFAULT, AddStarterState.fromMap(base + mapOf("radius" to 10001)).radius)
        assertEquals(StarterRadius.DEFAULT, AddStarterState.fromMap(base + mapOf("radius" to Double.NaN)).radius)
        assertEquals(StarterRadius.DEFAULT, AddStarterState.fromMap(base + mapOf("radius" to "400")).radius)
        assertEquals(StarterRadius.DEFAULT, AddStarterState.fromMap(base).radius)
    }

    @Test fun choosingAnotherKindOrCapturingClearsThePlace() {
        val s = f.setRadius(withPlace(), 900)
        val other = f.chooseKind(s, StarterKind.WIFI)
        assertNull(other.latitude)
        assertNull(other.longitude)
        assertEquals(StarterRadius.DEFAULT, other.radius)
        assertEquals(s, f.chooseKind(s, StarterKind.GEOFENCE))
        val captured = f.capture(s, "text")
        assertNull(captured.latitude)
        assertEquals(StarterRadius.DEFAULT, captured.radius)
        assertEquals("Dam 1", s.capturedLabel)
    }

    @Test fun capturePlaceIgnoresBadCoordinates() {
        val s = atPlace()
        assertEquals(s, f.capturePlace(s, Double.NaN, 4.0, null))
        assertEquals(s, f.capturePlace(s, 91.0, 4.0, null))
        assertNull(f.capturePlace(s, 10.0, 20.0, "  ").capturedLabel)
    }

    @Test fun backFromTheRadiusSubStepClearsThePlaceAndStaysInCapture() {
        val s = f.setRadius(withPlace(), 900)
        val b = f.back(s)!!
        assertEquals(AddStep.CAPTURE, b.step)
        assertNull(b.latitude)
        assertNull(b.longitude)
        assertNull(b.capturedLabel)
        assertEquals(AddStep.SOURCE, f.back(b)!!.step)
    }

    @Test fun placeCanAdvanceNeedsValidCoordinatesAndRadius() {
        assertFalse(f.canAdvance(atPlace()))
        assertEquals(AddStep.CAPTURE, f.next(atPlace()).step)
        assertTrue(f.canAdvance(withPlace()))
        assertEquals(AddStep.NAME_REVIEW, f.next(withPlace()).step)
        // a text capture does not make a place
        assertFalse(f.canAdvance(atPlace().copy(captured = "text")))
        assertFalse(f.canAdvance(withPlace().copy(latitude = 95.0)))
        assertFalse(f.canAdvance(withPlace().copy(longitude = Double.POSITIVE_INFINITY)))
        assertFalse(f.canAdvance(withPlace().copy(radius = 49)))
        assertFalse(f.canAdvance(withPlace().copy(radius = 10001)))
        assertEquals(10000, f.setRadius(withPlace(), 99999).radius)
        assertEquals(50, f.setRadius(withPlace(), 1).radius)
    }

    @Test fun anotherPlaceCanBeChosenFromTheRadius() {
        val s = f.chooseOtherPlace(f.setRadius(withPlace(), 700).copy(capturedLabel = "Dam 1", changing = true))
        assertNull(s.latitude)
        assertNull(s.longitude)
        assertNull(s.capturedLabel)
        assertEquals(AddStep.CAPTURE, s.step)
        assertEquals(700, s.radius)
        assertFalse(f.canAdvance(s))
    }

    @Test fun whatWasCapturedIsNotPrinted() {
        val s = withPlace().copy(captured = "secret-tag", capturedLabel = "Dam 1", name = "Home", latitude = 52.25, longitude = 5.75)
        val printed = listOf(
            s, StarterAddBeacon.Seen("secret-uuid", 1, 2), StarterAddBluetooth.Device("00:11:22:33:44:55", "My car"),
            StarterAddPlace.Picked(52.25, 5.75, "Dam 1"), StarterAddPlace.Bounds(52.25, 5.75, 52.25, 5.75),
            StarterAddWifi.Options("HomeNet", listOf("HomeNet"), wifiOff = false, needsLocation = false),
        ).joinToString()
        listOf("secret", "Dam 1", "Home", "52.25", "5.75", "00:11", "My car").forEach { assertFalse(it, printed.contains(it)) }
    }

    @Test fun aSecondFinishHandsNothingBack() {
        val once = FinishOnce()
        assertTrue(once.take())
        assertFalse(once.take())
    }
}
