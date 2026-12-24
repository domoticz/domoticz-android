package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind

object RoutineConversion {
    /** The events a trigger of [kind] has; the first is the one a routine starts with. */
    fun events(kind: TriggerKind): List<TriggerEvent> = when (kind) {
        TriggerKind.NFC, TriggerKind.QR, TriggerKind.SPEECH -> listOf(TriggerEvent.FIRE)
        TriggerKind.WIFI, TriggerKind.BLUETOOTH -> listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT)
        TriggerKind.BEACON, TriggerKind.GEOFENCE -> listOf(TriggerEvent.ENTER, TriggerEvent.EXIT)
    }
}
