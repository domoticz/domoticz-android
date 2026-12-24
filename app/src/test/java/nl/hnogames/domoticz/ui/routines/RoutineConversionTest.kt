package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Test

class RoutineConversionTest {
    @Test fun events_perKind_arrivingFirst() {
        val expected = mapOf(
            StarterKind.NFC to listOf(StarterEvent.FIRE),
            StarterKind.QR to listOf(StarterEvent.FIRE),
            StarterKind.SPEECH to listOf(StarterEvent.FIRE),
            StarterKind.WIFI to listOf(StarterEvent.CONNECT, StarterEvent.DISCONNECT),
            StarterKind.BLUETOOTH to listOf(StarterEvent.CONNECT, StarterEvent.DISCONNECT),
            StarterKind.BEACON to listOf(StarterEvent.ENTER, StarterEvent.EXIT),
            StarterKind.GEOFENCE to listOf(StarterEvent.ENTER, StarterEvent.EXIT),
        )
        StarterKind.values().forEach { assertEquals(expected[it], RoutineConversion.events(it)) }
    }
}
