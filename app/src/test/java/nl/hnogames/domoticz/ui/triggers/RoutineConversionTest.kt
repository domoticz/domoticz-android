package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Test

class RoutineConversionTest {
    @Test fun events_perKind_arrivingFirst() {
        val expected = mapOf(
            TriggerKind.NFC to listOf(TriggerEvent.FIRE),
            TriggerKind.QR to listOf(TriggerEvent.FIRE),
            TriggerKind.SPEECH to listOf(TriggerEvent.FIRE),
            TriggerKind.WIFI to listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT),
            TriggerKind.BLUETOOTH to listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT),
            TriggerKind.BEACON to listOf(TriggerEvent.ENTER, TriggerEvent.EXIT),
            TriggerKind.GEOFENCE to listOf(TriggerEvent.ENTER, TriggerEvent.EXIT),
        )
        TriggerKind.values().forEach { assertEquals(expected[it], RoutineConversion.events(it)) }
    }
}
