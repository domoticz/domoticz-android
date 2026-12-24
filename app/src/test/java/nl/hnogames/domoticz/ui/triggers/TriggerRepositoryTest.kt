package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Test

class TriggerRepositoryTest {
    @Test
    fun masterChangeRunsEffect() {
        val events = ArrayList<String>()
        val effects = object : TriggerSideEffects {
            override fun masterChanged(kind: TriggerKind, on: Boolean) { events.add("master ${kind.name} $on") }
        }
        TriggerRepository(effects, { emptyList() }, { null }).masterChanged(TriggerKind.WIFI, true)
        assertEquals(listOf("master WIFI true"), events)
    }
}
