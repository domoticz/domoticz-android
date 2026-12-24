package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddTriggerFlowTest {
    private val f = AddTriggerFlow

    private fun atCapture() = f.next(f.chooseKind(f.start(), TriggerKind.WIFI))
    private fun atAction() = f.next(f.capture(atCapture(), "MyNet"))

    @Test fun startsAtSourceCannotAdvanceWithoutKind() {
        val s = f.start()
        assertEquals(AddStep.SOURCE, s.step)
        assertFalse(f.canAdvance(s))
        assertEquals(s, f.next(s))
    }

    @Test fun happyPathReachesNameReview() {
        assertEquals(AddStep.CAPTURE, atCapture().step)
        assertEquals(AddStep.ACTION, atAction().step)
        val s = f.next(f.linkDevice(atAction(), 5, "Lamp", false, null))
        assertEquals(AddStep.NAME_REVIEW, s.step)
        assertFalse(f.canSave(s))
        val named = f.rename(s, "Home")
        assertTrue(f.canSave(named))
        assertTrue(named.enabledOnSave)
        assertEquals(named, f.next(named))
    }

    @Test fun captureNeedsText() {
        assertFalse(f.canAdvance(atCapture()))
        assertFalse(f.canAdvance(f.capture(atCapture(), "  ")))
        assertEquals(AddStep.CAPTURE, f.next(atCapture()).step)
    }

    @Test fun actionNeedsDevice() {
        assertFalse(f.canAdvance(atAction()))
        assertEquals(AddStep.ACTION, f.next(atAction()).step)
    }

    @Test fun backWalksBackAndExitsAtSource() {
        val s = f.next(f.linkDevice(atAction(), 5, "Lamp", false, null))
        assertEquals(AddStep.ACTION, f.back(s)!!.step)
        assertEquals(AddStep.CAPTURE, f.back(f.back(s)!!)!!.step)
        assertEquals(AddStep.SOURCE, f.back(atCapture())!!.step)
        assertNull(f.back(f.start()))
    }

    @Test fun skipDeviceSavesDisabled() {
        val s = f.skipDevice(f.linkDevice(atAction(), 5, "Lamp", true, "L"))
        assertEquals(AddStep.NAME_REVIEW, s.step)
        assertEquals(0, s.deviceIdx)
        assertEquals("", s.deviceName)
        assertFalse(s.isSceneOrGroup)
        assertNull(s.value)
        assertTrue(s.deviceSkipped)
        assertFalse(s.enabledOnSave)
        assertTrue(f.canSave(f.rename(s, "x")))
    }

    @Test fun skipDeviceOnlyFromActionStep() {
        val s = atCapture()
        assertEquals(s, f.skipDevice(s))
    }

    @Test fun linkingAfterSkipClearsSkip() {
        val s = f.linkDevice(f.skipDevice(atAction()), 3, "Fan", false, null)
        assertFalse(s.deviceSkipped)
        assertTrue(s.enabledOnSave)
    }

    @Test fun changingKindDropsCapture() {
        val s = f.chooseKind(f.capture(atCapture(), "MyNet"), TriggerKind.NFC)
        assertNull(s.captured)
        assertEquals("MyNet", f.chooseKind(f.capture(atCapture(), "MyNet"), TriggerKind.WIFI).captured)
    }

    @Test fun suggestionNeverOverwritesTypedName() {
        val s = f.suggestName(atAction(), "MyNet")
        assertEquals("MyNet", s.name)
        val typed = f.suggestName(f.rename(s, "Mine"), "Other")
        assertEquals("Mine", typed.name)
    }

    @Test fun roundTripsThroughPlainMap() {
        val s = f.rename(f.next(f.linkDevice(atAction(), 5, "Lamp", true, "L2")), "Home")
        val m = s.toMap()
        for (v in m.values) assertTrue(v == null || v is String || v is Int || v is Double || v is Boolean)
        assertEquals(s, AddTriggerState.fromMap(m))
        val skipped = f.skipDevice(atAction())
        assertEquals(skipped, AddTriggerState.fromMap(skipped.toMap()))
    }

    @Test fun capturedLabelSurvivesTheMapAndIsDroppedWithTheKind() {
        val s = f.capture(f.chooseKind(f.start(), TriggerKind.BLUETOOTH), "AA:BB:CC:DD:EE:FF", "Car")
        assertEquals("Car", s.capturedLabel)
        assertEquals(s, AddTriggerState.fromMap(s.toMap()))
        val other = f.chooseKind(s, TriggerKind.WIFI)
        assertNull(other.captured)
        assertNull(other.capturedLabel)
        assertNull(f.capture(s, "11:22:33:44:55:66").capturedLabel)
    }

    @Test fun badMapStartsOver() {
        assertEquals(f.start(), AddTriggerState.fromMap(null))
        assertEquals(f.start(), AddTriggerState.fromMap(mapOf("step" to "ACTION")))
        assertEquals(f.start(), AddTriggerState.fromMap(mapOf("step" to "ACTION", "kind" to "NOPE")))
        val s = AddTriggerState.fromMap(mapOf("step" to 7, "kind" to "NFC", "deviceIdx" to "x"))
        assertEquals(AddStep.SOURCE, s.step)
        assertEquals(TriggerKind.NFC, s.kind)
        assertEquals(0, s.deviceIdx)
    }

    @Test fun mapNeverHoldsAPassword() {
        assertFalse(f.start().toMap().keys.any { it.contains("assword", ignoreCase = true) })
    }

    @Test fun protectedDeviceWithoutPasswordIsAskedAgain() {
        val s = f.next(f.linkDevice(atAction(), 5, "Door", false, null, needsPassword = true))
        assertTrue(s.needsPassword)
        assertTrue(f.passwordMissing(s, null))
        assertTrue(f.passwordMissing(s, ""))
        assertFalse(f.passwordMissing(s, "secret"))
    }

    @Test fun flagSurvivesSavedStateWhilePasswordDoesNot() {
        val s = f.next(f.linkDevice(atAction(), 5, "Door", false, null, needsPassword = true))
        val back = AddTriggerState.fromMap(s.toMap())
        assertTrue(back.needsPassword)
        assertTrue(f.passwordMissing(back, null))
    }

    @Test fun deviceWithoutPasswordNeverAsks() {
        val s = f.next(f.linkDevice(atAction(), 5, "Lamp", false, null))
        assertFalse(f.passwordMissing(s, null))
    }

    @Test fun skippingOrRelinkingClearsTheFlag() {
        val s = f.linkDevice(atAction(), 5, "Door", false, null, needsPassword = true)
        assertFalse(f.skipDevice(s).needsPassword)
        assertFalse(f.linkDevice(s, 6, "Lamp", false, null).needsPassword)
        assertFalse(f.passwordMissing(f.skipDevice(s), null))
    }

    @Test fun savedMapOfEveryKindHoldsOnlyPlainValuesAndTheRawCapturedText() {
        val ssid = "Home\u200E \u202E\u0000é🚗"
        val label = "Car\u061C kit"
        val sentinel = "S3NTINEL-pw"
        for (kind in TriggerKind.values()) {
            val captured = when (kind) {
                TriggerKind.WIFI -> ssid
                TriggerKind.BLUETOOTH -> "AA:BB:CC:DD:EE:FF"
                else -> "abc123"
            }
            val labelOf = if (kind == TriggerKind.BLUETOOTH) label else null
            val s = f.linkDevice(f.next(f.capture(f.next(f.chooseKind(f.start(), kind)), captured, labelOf)), 5, "Lamp", false, "Level 1", needsPassword = true)
            val map = s.toMap()
            for ((k, v) in map) {
                assertTrue("$kind $k holds a ${v?.javaClass}", v == null || v is String || v is Int || v is Double || v is Boolean)
                assertFalse("$kind $k holds the secret", v is String && v.contains(sentinel))
            }
            assertEquals(captured, map["captured"])
            assertEquals(labelOf, map["capturedLabel"])
            assertEquals(true, map["protectedDevice"])
            // survives a save and restore as it was: nothing is made safe or cleaned in the stored state
            assertEquals(s, AddTriggerState.fromMap(map))
        }
    }

    @Test fun beaconKeepsMajorAndMinorThroughSavedStateAndDropsThemWithTheKind() {
        val atBeacon = f.next(f.chooseKind(f.start(), TriggerKind.BEACON))
        val s = f.next(f.captureBeacon(atBeacon, "c5eac9cc-4643-4e2c-a368-a7f3d5a34341", 65535, 7))
        assertEquals(AddStep.ACTION, s.step)
        assertEquals(65535, s.toMap()["major"])
        assertEquals(7, s.toMap()["minor"])
        assertEquals(s, AddTriggerState.fromMap(s.toMap()))
        // a plain capture or another kind never keeps an old beacon's numbers
        assertEquals(0, f.capture(s, "x").major)
        assertEquals(0, f.chooseKind(s, TriggerKind.QR).minor)
        assertNull(f.chooseKind(s, TriggerKind.QR).captured)
        // older saved state has no numbers
        assertEquals(0, AddTriggerState.fromMap(s.toMap() - "major" - "minor").major)
    }

    @Test fun savedMapHoldsNoSecretAndOnlyPlainValues() {
        val sentinel = "S3NTINEL-pw"
        // the link path: the controller passes only "a password exists" on, never the text
        val s = f.linkDevice(atAction(), 5, "Lamp", false, "Level 1", needsPassword = sentinel != null)
        assertTrue(s.needsPassword)
        for ((k, v) in s.toMap()) {
            assertTrue("$k holds a ${v?.javaClass}", v == null || v is String || v is Int || v is Double || v is Boolean)
            assertFalse("$k holds the secret", v == sentinel)
            assertFalse("$k contains the secret", v is String && v.contains(sentinel))
        }
        assertEquals(true, s.toMap()["protectedDevice"])
    }

    private fun atVoice() = f.next(f.chooseKind(f.start(), TriggerKind.SPEECH))

    @Test fun voiceCaptureNeedsAPhraseAndGoesOn() {
        val s = atVoice()
        assertEquals(AddStep.CAPTURE, s.step)
        assertEquals(TriggerKind.SPEECH, s.kind)
        assertFalse(f.canAdvance(s))
        assertFalse(f.canAdvance(f.capture(s, "  ")))
        val withPhrase = f.capture(s, "lights on")
        assertTrue(f.canAdvance(withPhrase))
        assertEquals(AddStep.ACTION, f.next(withPhrase).step)
    }

    @Test fun voiceStateSurvivesThePlainMapAndHoldsNoSecret() {
        val sentinel = "s3cret-pw"
        val s = f.next(f.capture(atVoice(), "lights on")).let { f.linkDevice(it, 7, "Lamp", false, null, needsPassword = false) }
        val m = s.toMap()
        assertEquals(s, AddTriggerState.fromMap(m))
        assertEquals("SPEECH", m["kind"])
        for ((k, v) in m) {
            assertTrue("$k holds a ${v?.javaClass}", v == null || v is String || v is Int || v is Double || v is Boolean)
            assertFalse("$k holds the secret", v == sentinel)
        }
    }

    private fun atPlace() = f.next(f.chooseKind(f.start(), TriggerKind.GEOFENCE))
    private fun withPlace() = f.capturePlace(atPlace(), 52.37, 4.9, "Dam 1")

    @Test fun placeSurvivesThePlainMapWithDoublesAndRadius() {
        val s = f.setRadius(withPlace(), 750)
        val m = s.toMap()
        assertEquals(52.37, m["latitude"] as Double, 0.0)
        assertEquals(750, m["radius"])
        for (v in m.values) assertTrue(v == null || v is String || v is Int || v is Double || v is Boolean)
        assertEquals(s, AddTriggerState.fromMap(m))
        // numbers that came back as another Number type (a Bundle or JSON round trip) are read the same
        assertEquals(s, AddTriggerState.fromMap(m + mapOf("radius" to 750L, "latitude" to 52.37)))
    }

    @Test fun corruptPlaceValuesFallBack() {
        val base = mapOf("step" to "CAPTURE", "kind" to "GEOFENCE")
        assertNull(AddTriggerState.fromMap(base + mapOf("latitude" to "x", "longitude" to 4.0)).latitude)
        assertNull(AddTriggerState.fromMap(base + mapOf("latitude" to 91.0, "longitude" to 4.0)).longitude)
        assertNull(AddTriggerState.fromMap(base + mapOf("latitude" to Double.NaN, "longitude" to 4.0)).latitude)
        assertNull(AddTriggerState.fromMap(base + mapOf("latitude" to 10.0, "longitude" to 181.0)).latitude)
        assertNull(AddTriggerState.fromMap(base + mapOf("latitude" to 10.0)).latitude)
        assertEquals(TriggerRadius.DEFAULT, AddTriggerState.fromMap(base + mapOf("radius" to 5)).radius)
        assertEquals(TriggerRadius.DEFAULT, AddTriggerState.fromMap(base + mapOf("radius" to 10001)).radius)
        assertEquals(TriggerRadius.DEFAULT, AddTriggerState.fromMap(base + mapOf("radius" to Double.NaN)).radius)
        assertEquals(TriggerRadius.DEFAULT, AddTriggerState.fromMap(base + mapOf("radius" to "400")).radius)
        assertEquals(TriggerRadius.DEFAULT, AddTriggerState.fromMap(base).radius)
    }

    @Test fun choosingAnotherKindOrCapturingClearsThePlace() {
        val s = f.setRadius(withPlace(), 900)
        val other = f.chooseKind(s, TriggerKind.WIFI)
        assertNull(other.latitude)
        assertNull(other.longitude)
        assertEquals(TriggerRadius.DEFAULT, other.radius)
        assertEquals(s, f.chooseKind(s, TriggerKind.GEOFENCE))
        val captured = f.capture(s, "text")
        assertNull(captured.latitude)
        assertEquals(TriggerRadius.DEFAULT, captured.radius)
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
        assertEquals(AddStep.ACTION, f.next(withPlace()).step)
        // a text capture does not make a place
        assertFalse(f.canAdvance(atPlace().copy(captured = "text")))
        assertFalse(f.canAdvance(withPlace().copy(latitude = 95.0)))
        assertFalse(f.canAdvance(withPlace().copy(longitude = Double.POSITIVE_INFINITY)))
        assertFalse(f.canAdvance(withPlace().copy(radius = 49)))
        assertFalse(f.canAdvance(withPlace().copy(radius = 10001)))
        assertEquals(10000, f.setRadius(withPlace(), 99999).radius)
        assertEquals(50, f.setRadius(withPlace(), 1).radius)
    }

    @Test fun placeMapHoldsNoSecret() {
        val s = f.linkDevice(f.next(withPlace()), 5, "Door", false, null, needsPassword = true)
        assertFalse(s.toMap().keys.any { it.contains("assword", ignoreCase = true) && it != "protectedDevice" })
        assertEquals(true, s.toMap()["protectedDevice"])
    }

    @Test fun presetQrStartsAtTheActionStepWithTheCode() {
        val s = f.presetQr("68656C6C6F")!!
        assertEquals(AddStep.ACTION, s.step)
        assertEquals(TriggerKind.QR, s.kind)
        assertEquals("68656C6C6F", s.captured)
        assertFalse(f.canAdvance(s))
    }

    @Test fun presetQrRefusesWhatIsNotAScannedCode() {
        assertNull(f.presetQr(null))
        assertNull(f.presetQr(""))
        assertNull(f.presetQr("ABC"))
        assertNull(f.presetQr("ZZ"))
        assertNull(f.presetQr("68 65"))
        assertNull(f.presetQr("A".repeat(8194)))
        assertNotNull(f.presetQr("A".repeat(8192)))
    }

    @Test fun presetSurvivesTheMapAndBackGoesToCapture() {
        val s = f.presetQr("68656C6C6F")!!
        assertEquals(s, AddTriggerState.fromMap(HashMap(s.toMap())))
        assertEquals(AddStep.CAPTURE, f.back(s)!!.step)
    }

    private fun routineAtCapture(kind: TriggerKind) =
        f.next(f.chooseKind(AddTriggerState(forRoutine = true), kind))

    @Test fun forARoutineThereIsNoDeviceStepAndTheTriggerIsSavedEnabled() {
        val name = f.next(f.capture(routineAtCapture(TriggerKind.NFC), "04AB"))
        assertEquals(AddStep.NAME_REVIEW, name.step)
        assertFalse(name.hasDevice)
        assertTrue(name.enabledOnSave)
        assertEquals(listOf(AddStep.SOURCE, AddStep.CAPTURE, AddStep.NAME_REVIEW), name.steps)
        assertEquals(AddStep.CAPTURE, f.back(name)!!.step)
        assertTrue(TriggerAddNfc.entry(name, "s1", "Home", null, true).isEnabled)
        assertFalse(TriggerAddNfc.entry(name.copy(forRoutine = false), "s1", "Home", null, true).isEnabled)
        assertEquals(AddStep.values().toList(), f.start().steps)
    }

    @Test fun theRoutineModeSurvivesSavedState() {
        val atSource = AddTriggerState(forRoutine = true)
        assertTrue(AddTriggerState.fromMap(atSource.toMap()).forRoutine)
        val captured = routineAtCapture(TriggerKind.WIFI)
        assertEquals(captured, AddTriggerState.fromMap(captured.toMap()))
        assertFalse(AddTriggerState.fromMap(f.start().toMap()).forRoutine)
    }

    @Test fun aSecondFinishStoresNothingForARoutine() {
        val routine = FinishOnce()
        assertTrue(routine.take(forRoutine = true))
        assertFalse(routine.take(forRoutine = true))
        val plain = FinishOnce()
        assertTrue(plain.take(forRoutine = false))
        assertTrue(plain.take(forRoutine = false))
    }

    @Test fun theReturnModeSurvivesTheSavedState() {
        val s = AddTriggerState(forRoutine = true, returnEntry = true)
        assertEquals(s, AddTriggerState.fromMap(s.toMap()))
        val captured = s.copy(step = AddStep.NAME_REVIEW, kind = TriggerKind.NFC, captured = "tag", name = "Door")
        assertEquals(captured, AddTriggerState.fromMap(captured.toMap()))
    }

    @Test fun aReturnedEntryIsNotStoredAndAnnouncesNoMasterSwitch() {
        val s = AddTriggerState(forRoutine = true, returnEntry = true)
        var stored = 0
        var given = 0
        assertEquals(AddFinished.Returned, f.finish(s, { stored++; "x" }, { given++ }))
        assertEquals(0, stored)
        assertEquals(1, given)
        assertEquals(AddFinished.Stored("x"), f.finish(s.copy(returnEntry = false), { stored++; "x" }, { given++ }))
        assertEquals(1, stored)
        assertEquals(1, given)
        assertFalse(f.showsMasterNote(s, turnOn = true, kindOn = false))
        assertTrue(f.showsMasterNote(s.copy(returnEntry = false), turnOn = true, kindOn = false))
    }
}
