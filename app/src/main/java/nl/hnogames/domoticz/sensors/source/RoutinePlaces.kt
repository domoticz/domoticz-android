package nl.hnogames.domoticz.sensors.source

import android.content.Context
import nl.hnogames.domoticz.routines.engine.RoutineRegistrations
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.sensors.NamedPlace

class RoutinePlaces(context: Context) : PlaceSource {
    private val app = context.applicationContext

    override fun places(): List<NamedPlace>? =
        RoutineRegistrations.namedPlaces(RoutineStore.unconverted(app).list())
}
