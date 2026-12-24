package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerAddPlaceTest {
    private val p = TriggerAddPlace

    private fun state(address: String? = null) = AddTriggerFlow.capturePlace(
        AddTriggerFlow.chooseKind(AddTriggerFlow.start(), TriggerKind.GEOFENCE), 52.3702, 4.8952, address,
    )

    @Test fun coordinateEdges() {
        assertTrue(p.validCoordinates(90.0, 180.0))
        assertTrue(p.validCoordinates(-90.0, -180.0))
        assertTrue(p.validCoordinates(0.0, 0.0))
        assertFalse(p.validCoordinates(90.0001, 0.0))
        assertFalse(p.validCoordinates(0.0, -180.0001))
        assertFalse(p.validCoordinates(Double.NaN, 0.0))
        assertFalse(p.validCoordinates(0.0, Double.NaN))
        assertFalse(p.validCoordinates(Double.POSITIVE_INFINITY, 0.0))
        assertFalse(p.validCoordinates(0.0, Double.NEGATIVE_INFINITY))
    }

    @Test fun lekuWithAMissingExtraGivesNoPlace() {
        assertNull(p.fromLeku(false, 0.0, true, 5.0, "x"))
        assertNull(p.fromLeku(true, 5.0, false, 0.0, "x"))
        assertNull(p.fromLeku(true, 95.0, true, 5.0, "x"))
        assertNull(p.fromLeku(true, Double.NaN, true, 5.0, "x"))
        val ok = p.fromLeku(true, 52.0, true, 5.0, "  Dam 1 ")!!
        assertEquals(TriggerAddPlace.Picked(52.0, 5.0, "Dam 1"), ok)
        assertNull(p.fromLeku(true, 0.0, true, 0.0, " ")!!.address)
        assertNull(p.fromLeku(true, 0.0, true, 0.0, null)!!.address)
    }

    @Test fun mapsKey() {
        assertFalse(p.mapsKeyUsable(null))
        assertFalse(p.mapsKeyUsable("null"))
        assertFalse(p.mapsKeyUsable(" null "))
        assertFalse(p.mapsKeyUsable(""))
        assertFalse(p.mapsKeyUsable(" "))
        assertTrue(p.mapsKeyUsable("AIzaSyExample"))
    }

    @Test fun sliderRoundTrips() {
        assertEquals(0, p.sliderPosition(50))
        assertEquals(1000, p.sliderPosition(10000))
        assertEquals(50, p.metresAt(p.sliderPosition(50)))
        assertEquals(400, p.metresAt(p.sliderPosition(400)))
        assertEquals(10000, p.metresAt(p.sliderPosition(10000)))
        assertEquals(p.sliderPosition(400), p.defaultPosition)
        assertEquals(50, p.metresAt(-5))
        assertEquals(10000, p.metresAt(5000))
    }

    @Test fun sliderIsMonotonicAndInRange() {
        var last = 0
        for (i in 0..TriggerAddPlace.SLIDER_MAX) {
            val m = p.metresAt(i)
            assertTrue("at $i: $m < $last", m >= last)
            assertTrue(m in TriggerRadius.RANGE)
            last = m
        }
        var pos = 0
        for (m in TriggerRadius.RANGE step 10) {
            val at = p.sliderPosition(m)
            assertTrue(at >= pos)
            pos = at
        }
    }

    @Test fun boundsNearAPole() {
        val b = p.bounds(89.9, 10.0, 10000)
        assertTrue(b.north <= 85.0 && b.south >= -85.0)
        assertTrue(b.south <= b.north)
        assertTrue(b.west in -180.0..180.0 && b.east in -180.0..180.0)
        val s = p.bounds(-90.0, 10.0, 10000)
        assertTrue(s.south >= -85.0 && s.north <= 85.0)
    }

    @Test fun boundsAcrossTheAntimeridianWrap() {
        val b = p.bounds(0.0, 179.99, 10000)
        assertTrue(b.west in -180.0..180.0 && b.east in -180.0..180.0)
        assertTrue("crosses: west ${b.west} > east ${b.east}", b.west > b.east)
        val w = p.bounds(0.0, -179.99, 10000)
        assertTrue(w.west > w.east)
        val plain = p.bounds(52.0, 5.0, 400)
        assertTrue(plain.west < 5.0 && 5.0 < plain.east && plain.south < 52.0 && 52.0 < plain.north)
    }

    @Test fun entryCarriesThePlaceNameAndRadius() {
        val s = AddTriggerFlow.setRadius(AddTriggerFlow.rename(state("Dam 1"), " Home "), 750)
        val e = p.entry(s, 7)
        assertEquals(7, e.id)
        assertEquals("Home", e.name)
        assertEquals(52.3702, e.location.latitude, 0.0)
        assertEquals(750, e.radius)
        assertNull(e.address)
    }

    @Test fun nextIdIsAboveTheHighest() {
        assertEquals(1, p.nextId(null))
        assertEquals(6, p.nextId(listOf(2, 5, 1)))
    }

    @Test fun suggestionUsesAddressOrCoordinates() {
        assertEquals("Dam 1", p.suggestion(state("Dam 1"), emptyList()))
        assertEquals("Place 52.370, 4.895", p.suggestion(state(null), emptyList()))
        assertEquals("", p.suggestion(AddTriggerFlow.start(), emptyList()))
        assertEquals("Dam 1 2", p.suggestion(state("Dam 1"), listOf("dam 1")))
        val long = p.suggestion(state("A".repeat(100)), emptyList())
        assertEquals(TriggerNameSuggestion.MAX_PART, long.length)
    }

    @Test fun suggestionUsesTheGivenFallbackName() {
        assertEquals("Plek 52.370, 4.895", p.suggestion(state(null), emptyList(), "Plek"))
        // an address wins over the fallback name
        assertEquals("Dam 1", p.suggestion(state("Dam 1"), emptyList(), "Plek"))
    }

    @Test fun suggestionOfAHostileAddressIsMadeSafe() {
        val s = p.suggestion(state("Home‮evil\nline\u0000"), emptyList())
        assertFalse(s.any { it.isISOControl() || it == '‮' })
        assertTrue(s.contains("U+202E"))
    }

    @Test fun fixOnlyRunsOnTheResumedPlaceStep() {
        val atCapture = AddTriggerFlow.next(AddTriggerFlow.chooseKind(AddTriggerFlow.start(), TriggerKind.GEOFENCE))
        assertTrue(p.fixMayRun(atCapture, true))
        assertFalse(p.fixMayRun(atCapture, false))
        assertFalse(p.fixMayRun(AddTriggerFlow.start(), true))
        assertFalse(p.fixMayRun(AddTriggerFlow.next(AddTriggerFlow.chooseKind(AddTriggerFlow.start(), TriggerKind.WIFI)), true))
    }

    @Test fun nextIdSkipsPlacesThatRoutinesStillUse() {
        org.junit.Assert.assertEquals(3, TriggerAddPlace.nextId(listOf(1, 2)))
        org.junit.Assert.assertEquals(8, TriggerAddPlace.nextId(listOf(1, 2), listOf("7", "x")))
        org.junit.Assert.assertEquals(8, TriggerAddPlace.nextId(emptyList(), listOf("7")))
    }
}
