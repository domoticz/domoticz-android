package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Test

class StarterRepositoryTest {
    @Test
    fun masterChangeRunsEffect() {
        val events = ArrayList<String>()
        val effects = object : StarterSideEffects {
            override fun masterChanged(kind: StarterKind, on: Boolean) { events.add("master ${kind.name} $on") }
        }
        StarterRepository(effects, { emptyList() }, { null }).masterChanged(StarterKind.WIFI, true)
        assertEquals(listOf("master WIFI true"), events)
    }
}
