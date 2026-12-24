package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind

object RoutineConversion {
    /** The events a starter of [kind] has; the first is the one a routine starts with. */
    fun events(kind: StarterKind): List<StarterEvent> = when (kind) {
        StarterKind.NFC, StarterKind.QR, StarterKind.SPEECH -> listOf(StarterEvent.FIRE)
        StarterKind.WIFI, StarterKind.BLUETOOTH -> listOf(StarterEvent.CONNECT, StarterEvent.DISCONNECT)
        StarterKind.BEACON, StarterKind.GEOFENCE -> listOf(StarterEvent.ENTER, StarterEvent.EXIT)
    }
}
