package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CompareKindTest {
    @Test
    fun temperatureFamilyShareOneKind() {
        assertEquals("temp", CompareKind.of("temp", "Temp", "LaCrosse TX3"))
        assertEquals("temp", CompareKind.of("temp", "Temp + Humidity", "THGN122/123"))
        assertEquals("temp", CompareKind.of("temp", "Thermostat", "SetPoint"))
    }

    @Test
    fun counterAndPercentageKeepTheirSubType() {
        assertEquals("counter:gas", CompareKind.of("counter", "General", "Gas"))
        assertEquals("counter:electric (instant+counter)", CompareKind.of("counter", "General", "Electric (Instant+Counter)"))
        assertEquals("percentage:custom sensor", CompareKind.of("Percentage", "General", "Custom Sensor"))
        assertEquals("counter:rfxmeter", CompareKind.of("counter", "RFXMeter", " "))
        assertEquals("counter", CompareKind.of("counter", null, null))
    }

    @Test
    fun otherSensorsAreTheirOwnKind() {
        assertEquals("rain", CompareKind.of("rain", "Rain", "Rain"))
        assertEquals("wind", CompareKind.of("wind", "Wind", "WTGR800"))
    }

    @Test
    fun noGraphNoKind() {
        assertNull(CompareKind.of(null, "Light/Switch", "Switch"))
        assertNull(CompareKind.of("  ", "x", "y"))
    }

    @Test
    fun candidatesOfTheAnchorsKind() {
        val all = listOf(
            CompareCandidate(1, "A", "temp"), CompareCandidate(2, "Gas", "counter:gas"),
            CompareCandidate(3, "B", "temp"), CompareCandidate(4, "Power", "counter:energy")
        )
        assertEquals(listOf(1, 3), CompareCandidates.sameKindAs(all, 3).map { it.idx })
        assertEquals(listOf(2), CompareCandidates.sameKindAs(all, 2).map { it.idx })
        assertEquals(emptyList<CompareCandidate>(), CompareCandidates.sameKindAs(all, 99))
        assertEquals(listOf(1, 3), CompareCandidates.ofKind(all, "temp").map { it.idx })
        assertEquals(emptyList<CompareCandidate>(), CompareCandidates.ofKind(all, null))
    }
}
